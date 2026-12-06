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
import java.util.Calendar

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
        if (!prefs.isInBlockWindow(now) || now + prefs.clockOffset < prefs.unlockedUntil) return false
        if (pkg == context.packageName || isAlwaysAllowed(context, pkg)) return false
        val blocked = prefs.blockedPackages
        if (!prefs.blockAll && pkg !in blocked && !BlockTargets.isFamilyBlocked(pkg, blocked)) return false
        return !isRoutineMediaApp(context, pkg)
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

    /** Every launcher installed (not just the default, which is "android" while none is chosen). */
    private fun homePackages(context: Context): Set<String> = context.packageManager.queryIntentActivities(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY
    ).map { it.activityInfo.packageName }.filter { it != "com.android.settings" }.toSet()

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
        val blocked = prefs.blockedPackages
        if (prefs.blockAll || blocked.isEmpty()) return false // with everything blocked, so is the browser
        if (!prefs.isInBlockWindow(now) || now + prefs.clockOffset < prefs.unlockedUntil) return false
        if (!BlockTargets.isBrowser(context, browser) || isBlocked(context, prefs, browser, now)) return false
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
        try {
            context.startActivity(
                Intent(context, BlockActivity::class.java)
                    .putExtra(BlockActivity.EXTRA_PACKAGE, pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        } catch (_: Throwable) {
            /* nothing else to do */
        }
    }

    /** Opens the blocked apps for a while and counts it against tonight's unlocks. */
    fun unlock(context: Context) {
        val prefs = PlusPrefs(context)
        syncNight(prefs)
        prefs.unlocksUsed = prefs.unlocksUsed + 1
        prefs.unlockedUntil = prefs.trustedNow() + prefs.unlockMinutes * 60_000L
    }

    /** Unlocks still allowed tonight, or null when there is no limit. */
    fun unlocksLeft(prefs: PlusPrefs): Int? {
        val limit = prefs.unlocksPerNight
        if (limit <= 0) return null
        syncNight(prefs)
        return (limit - prefs.unlocksUsed).coerceAtLeast(0)
    }

    private fun syncNight(prefs: PlusPrefs) {
        val night = nightStart(prefs)
        if (prefs.unlocksNight != night) {
            prefs.unlocksNight = night
            prefs.unlocksUsed = 0
        }
    }

    /** When the current (or last) blocking period started, by the trusted clock. */
    private fun nightStart(prefs: PlusPrefs): Long {
        val calendar = Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }
        val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val start = prefs.blockStartMinute
        val spansMidnight = start > prefs.blockEndMinute
        if ((spansMidnight && minute < prefs.blockEndMinute) || (!spansMidnight && minute < start)) {
            calendar.add(Calendar.DAY_OF_YEAR, -1)
        }
        calendar.set(Calendar.HOUR_OF_DAY, start / 60)
        calendar.set(Calendar.MINUTE, start % 60)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Throwable) {
        pkg
    }

    /** Apps with a launcher icon, for the picker. */
    fun launchableApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { LaunchableApp(it, label(context, it)) }
            .sortedBy { it.label.lowercase() }
    }

    fun minuteLabel(minuteOfDay: Int) = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)
}
