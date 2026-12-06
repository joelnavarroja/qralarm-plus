package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.telecom.TelecomManager
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService

/**
 * During the blocking hours, chosen apps (or every app but the essentials) open a block screen
 * instead; scanning the unlock code opens them for a few minutes.
 */
object AppBlocker {

    private var lastBlockedPackage: String? = null
    private var lastBlockAt = 0L

    data class LaunchableApp(val packageName: String, val label: String)

    fun isBlocked(context: Context, prefs: PlusPrefs, pkg: String, now: Long = System.currentTimeMillis()): Boolean {
        if (!prefs.isInBlockWindow(now) || now < prefs.unlockedUntil) return false
        if (pkg == context.packageName) return false
        return if (prefs.blockAll) !isAlwaysAllowed(context, pkg) else pkg in prefs.blockedPackages
    }

    /** Phone, keyboard, home screen and system screens stay usable when the whole phone is blocked. */
    fun isAlwaysAllowed(context: Context, pkg: String): Boolean {
        if (pkg in GuardService.SYSTEM_UI_PACKAGES || pkg == "android") return true
        if (pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("emergency")) return true
        if (pkg.contains("permissioncontroller") || pkg.contains("inputmethod")) return true
        if (pkg == homePackage(context) || pkg == keyboardPackage(context)) return true
        val dialer = try {
            context.getSystemService(TelecomManager::class.java).defaultDialerPackage
        } catch (_: Throwable) {
            null
        }
        return pkg == dialer
    }

    private fun homePackage(context: Context): String? = context.packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.MATCH_DEFAULT_ONLY
    )?.activityInfo?.packageName

    private fun keyboardPackage(context: Context): String? =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')

    /** Called by the guard for the app in front; shows the block screen over a blocked app. */
    fun enforce(context: Context, prefs: PlusPrefs, pkg: String) {
        val now = System.currentTimeMillis()
        if (!isBlocked(context, prefs, pkg, now)) return
        if (pkg == lastBlockedPackage && now - lastBlockAt < 1_000) return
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

    fun unlock(context: Context) {
        val prefs = PlusPrefs(context)
        prefs.unlockedUntil = System.currentTimeMillis() + prefs.unlockMinutes * 60_000L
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
