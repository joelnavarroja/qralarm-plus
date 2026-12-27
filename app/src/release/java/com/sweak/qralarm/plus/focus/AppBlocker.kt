package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityNodeInfo
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.routine.RoutineEngine

/**
 * During the blocking hours, chosen apps (or every app but the essentials) open a block screen
 * instead; scanning the unlock code opens them for a few minutes.
 */
object AppBlocker {

    private var lastBlockedPackage: String? = null
    private var lastBlockAt = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val recheck = Runnable { GuardService.instance?.enforceBlockOnForeground() }

    data class LaunchableApp(val packageName: String, val label: String)

    fun isBlocked(context: Context, prefs: PlusPrefs, pkg: String, now: Long = System.currentTimeMillis()): Boolean {
        val active = prefs.activeBlocks(now)
        if (active.isEmpty() || now + prefs.clockOffset < prefs.unlockedUntil) return false
        if (pkg == context.packageName) return false
        // The cheap check first: this runs on every screen change while a block is on.
        val hit = active.any { period ->
            val s = period.schedule
            !s.exempts(pkg) && (s.blockAll || pkg in s.packages || BlockTargets.isFamilyBlocked(pkg, s.packages))
        }
        return hit && !isAlwaysAllowed(context, pkg) && !isRoutineMediaApp(context, pkg)
    }

    /** The music app a running routine step opened (e.g. Spotify for the meditation) stays usable. */
    private fun isRoutineMediaApp(context: Context, pkg: String): Boolean {
        val snapshot = RoutineEngine.snapshot(context)
        val link = snapshot.step?.mediaLink?.trim().orEmpty()
        if (!snapshot.active || link.isBlank()) return false
        val opener = try {
            context.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)), 0)
                ?.activityInfo?.packageName
        } catch (_: Throwable) {
            null
        }
        return pkg == opener || (link.contains("spotify") && pkg.contains("spotify"))
    }

    /** Phone, keyboard, home screen and system screens stay usable when the whole phone is blocked. */
    fun isAlwaysAllowed(context: Context, pkg: String): Boolean {
        if (pkg in GuardService.SYSTEM_UI_PACKAGES || pkg == "android") return true
        if (pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("emergency")) return true
        if (pkg.contains("permissioncontroller") || pkg.contains("inputmethod")) return true
        // Calls, emergency calls and app installs (self-updates) live in their own packages:
        if (pkg.contains("incallui") || pkg == "com.android.phone" || pkg.contains("packageinstaller")) return true
        if (pkg in homePackages(context) || pkg == keyboardPackage(context)) return true
        val dialer = try {
            context.getSystemService(TelecomManager::class.java).defaultDialerPackage
        } catch (_: Throwable) {
            null
        }
        return pkg == dialer
    }

    @Volatile private var homeCache: Pair<Long, Set<String>>? = null

    /** Every launcher installed (not just the default, which is "android" while none is chosen). */
    private fun homePackages(context: Context): Set<String> {
        val now = System.currentTimeMillis()
        homeCache?.let { (at, set) -> if (now - at < 60_000L) return set }
        return context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY
        ).map { it.activityInfo.packageName }.filter { it != "com.android.settings" }.toSet()
            .also { homeCache = now to it }
    }

    private fun keyboardPackage(context: Context): String? =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')

    /** Called by the guard for the app in front; shows the block screen over a blocked app. */
    fun enforce(context: Context, prefs: PlusPrefs, pkg: String) {
        val now = System.currentTimeMillis()
        if (!isBlocked(context, prefs, pkg, now)) return
        if (pkg == lastBlockedPackage && now - lastBlockAt < 1_000) {
            // Just blocked it: look again in a moment instead of letting a quick swipe back through.
            handler.removeCallbacks(recheck)
            handler.postDelayed(recheck, 1_100)
            return
        }
        showBlockScreen(context, pkg, now)
    }

    /**
     * In a browser showing the website of a blocked app (tiktok.com for TikTok...): goes back
     * from it and shows the block screen for that app. Returns true if it did.
     */
    fun enforceSite(context: Context, prefs: PlusPrefs, browser: String, root: AccessibilityNodeInfo, back: () -> Unit): Boolean {
        val now = System.currentTimeMillis()
        val active = prefs.activeBlocks(now)
        if (active.isEmpty() || now + prefs.clockOffset < prefs.unlockedUntil) return false
        // With the whole phone blocked, so is the browser itself:
        if (!BlockTargets.isBrowser(context, browser) || isBlocked(context, prefs, browser, now)) return false
        val blocked = active.flatMap { it.schedule.packages }.toSet()
        if (blocked.isEmpty()) return false
        val domains = BlockTargets.blockedDomains(blocked)
        if (domains.isEmpty()) return false
        val address = BlockTargets.currentAddress(root, browser) ?: return false
        val app = BlockTargets.matchBlockedSite(address, domains) ?: return false
        if (app == lastBlockedPackage && now - lastBlockAt < 1_500) return true // already on it
        back() // leave the website (a tab opened just for it closes)
        lastBlockedPackage = app
        lastBlockAt = now
        // After the "back" is done, or it would land on the block screen and close it:
        handler.postDelayed({ showBlockScreen(context, app, System.currentTimeMillis()) }, 450)
        return true
    }

    private fun showBlockScreen(context: Context, pkg: String, now: Long) {
        lastBlockedPackage = pkg
        lastBlockAt = now
        // Covers the app at once: starting the block screen can take a moment (seconds on some phones).
        GuardService.instance?.showCover(pkg)
        try {
            context.startActivity(
                Intent(context, BlockActivity::class.java)
                    .putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (_: Throwable) {
            GuardService.instance?.coverFailed()
        }
    }

    /** Opens the blocked apps for a while and counts it against this block's unlocks. */
    fun unlock(context: Context) {
        val prefs = PlusPrefs(context)
        syncPeriod(prefs)
        prefs.unlocksUsed = prefs.unlocksUsed + 1
        prefs.unlockedUntil = prefs.trustedNow() + prefs.unlockMinutes * 60_000L
    }

    /** Unlocks still allowed in this block, or null when there is no limit. */
    fun unlocksLeft(prefs: PlusPrefs): Int? {
        val limit = prefs.unlocksPerNight
        if (limit <= 0) return null
        syncPeriod(prefs)
        return (limit - prefs.unlocksUsed).coerceAtLeast(0)
    }

    /** Each block (the one in force since the earliest start) gets its own count of unlocks. */
    private fun syncPeriod(prefs: PlusPrefs) {
        val start = prefs.activeBlocks().minOfOrNull { it.start } ?: return
        if (prefs.unlocksNight != start) {
            prefs.unlocksNight = start
            prefs.unlocksUsed = 0
        }
    }

    /** When the blocks in force end: the latest hour, and/or the routine they last for. */
    class BlockEnd(val time: String?, val routine: String?) {
        /** "a las 07:00", "al acabar la rutina de mañana"… */
        fun asReason() = listOfNotNull(time?.let { "a las $it" }, routine?.let { "al acabar la rutina $it" })
            .joinToString(" y ")

        /** "Hasta las 07:00", "Hasta que acabes la rutina de mañana"… */
        fun asUntil() = listOfNotNull(time?.let { "hasta las $it" }, routine?.let { "hasta que acabes la rutina $it" })
            .joinToString(" y ").replaceFirstChar { it.uppercase() }
    }

    fun blockEnd(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): BlockEnd? {
        val active = prefs.activeBlocks(now)
        if (active.isEmpty()) return null
        val latest = active.filter { it.end != null }.maxByOrNull { it.end!! }
        val routine = active.firstOrNull { it.end == null }?.schedule?.trigger
        return BlockEnd(
            // Trusted millis read as a time of day: the hour of the schedule, or a pomodoro's end.
            latest?.end?.let { end ->
                val at = java.util.Calendar.getInstance().apply { timeInMillis = end }
                minuteLabel(at.get(java.util.Calendar.HOUR_OF_DAY) * 60 + at.get(java.util.Calendar.MINUTE))
            },
            routine?.let { if (it == BlockSchedule.NIGHT) "de noche" else "de mañana" }
        )
    }

    /** True while a block of the evening or night is in force (the block screen says "go to sleep"). */
    fun isNightBlock(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Boolean =
        prefs.activeBlocks(now).any { p ->
            val s = p.schedule
            s.trigger == BlockSchedule.NIGHT || (s.trigger == BlockSchedule.HOURS && (s.startMinute > s.endMinute || s.startMinute >= 21 * 60))
        }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Throwable) {
        pkg
    }

    @Volatile private var appsCache: List<LaunchableApp>? = null

    /** The last list of apps read, to show at once while it is read again. */
    fun cachedApps(): List<LaunchableApp>? = appsCache

    /** Apps with a launcher icon, for the picker. Slow (reads every app): call it off the main thread. */
    fun launchableApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map { LaunchableApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
            .also { appsCache = it }
    }

    /** The name of an app without asking the system again when the list is already read. */
    fun cachedLabel(context: Context, pkg: String): String =
        appsCache?.firstOrNull { it.packageName == pkg }?.label ?: label(context, pkg)

    fun minuteLabel(minuteOfDay: Int) = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)
}
