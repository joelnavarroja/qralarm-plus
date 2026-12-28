package com.sweak.qralarm.plus.guard

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * When Android force-stops the app (battery savers, clearing recents on some phones) it also takes
 * the guard out of the accessibility list. With WRITE_SECURE_SETTINGS (granted once from a
 * computer) the app puts it back by itself every time it starts.
 */
object GuardHeal {

    fun command(context: Context) = "adb shell pm grant ${context.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"

    fun canHeal(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun component(context: Context) = ComponentName(context, GuardService::class.java).flattenToString()

    fun isEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val me = ComponentName(context, GuardService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /** Switches the guard back on if it was taken out; true if it did. */
    fun heal(context: Context): Boolean {
        if (!canHeal(context) || isEnabled(context)) return false
        return runCatching {
            val resolver = context.contentResolver
            val enabled = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val list = enabled.split(':').filter { it.isNotBlank() } + component(context)
            Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list.joinToString(":"))
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }.isSuccess
    }
}
