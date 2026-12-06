package com.sweak.qralarm.plus

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Settings of Despertar Plus, kept apart from upstream's own storage. */
class PlusPrefs(context: Context) {

    private val sp: SharedPreferences = context.applicationContext
        .createDeviceProtectedStorageContext()
        .getSharedPreferences("despertar_plus", Context.MODE_PRIVATE)

    // Guards while the alarm rings
    var blockLeaveAlarm: Boolean
        get() = sp.getBoolean("block_leave", true)
        set(v) = sp.edit { putBoolean("block_leave", v) }
    var blockPowerMenu: Boolean
        get() = sp.getBoolean("block_power", true)
        set(v) = sp.edit { putBoolean("block_power", v) }
    var blockVolumeDown: Boolean
        get() = sp.getBoolean("block_volume", true)
        set(v) = sp.edit { putBoolean("block_volume", v) }
    var resumeAfterReboot: Boolean
        get() = sp.getBoolean("resume_reboot", true)
        set(v) = sp.edit { putBoolean("resume_reboot", v) }
    var maxGuardMinutes: Int
        get() = sp.getInt("max_guard_min", 60)
        set(v) = sp.edit { putInt("max_guard_min", v) }

    // Protection of the app itself (force stop, uninstall, disabling the guard)
    var protectApp: Boolean
        get() = sp.getBoolean("protect_app", true)
        set(v) = sp.edit { putBoolean("protect_app", v) }
    var protectHoursBefore: Int
        get() = sp.getInt("protect_hours", 8)
        set(v) = sp.edit { putInt("protect_hours", v) }

    // Power menu calibration
    var powerMenuSignatures: Set<String>
        get() = sp.getStringSet("power_sigs", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("power_sigs", v) }
    var calibrateUntil: Long
        get() = sp.getLong("calibrate_until", 0)
        set(v) = sp.edit { putLong("calibrate_until", v) }

    // Morning routine
    var routineEnabled: Boolean
        get() = sp.getBoolean("routine_enabled", true)
        set(v) = sp.edit { putBoolean("routine_enabled", v) }
    var routineJson: String?
        get() = sp.getString("routine_json", null)
        set(v) = sp.edit { putString("routine_json", v) }
    var routineActive: Boolean
        get() = sp.getBoolean("routine_active", false)
        set(v) = sp.edit(commit = true) { putBoolean("routine_active", v) }
    var routineStepIndex: Int
        get() = sp.getInt("routine_step", 0)
        set(v) = sp.edit(commit = true) { putInt("routine_step", v) }
    var routineStepEndsAt: Long
        get() = sp.getLong("routine_step_ends", 0)
        set(v) = sp.edit(commit = true) { putLong("routine_step_ends", v) }

    // Updates
    var autoUpdate: Boolean
        get() = sp.getBoolean("auto_update", true)
        set(v) = sp.edit { putBoolean("auto_update", v) }
    var updateExemptUntil: Long
        get() = sp.getLong("update_exempt_until", 0)
        set(v) = sp.edit(commit = true) { putLong("update_exempt_until", v) }
    var lastUpdateStatus: String
        get() = sp.getString("update_status", "") ?: ""
        set(v) = sp.edit { putString("update_status", v) }

    // Shared state written by the guard service, read by the settings screen
    var nextAlarmMillis: Long
        get() = sp.getLong("next_alarm", 0)
        set(v) = sp.edit { putLong("next_alarm", v) }
    var ringingSince: Long
        get() = sp.getLong("ringing_since", 0)
        set(v) = sp.edit(commit = true) { putLong("ringing_since", v) }

    /** True while settings that could be used to escape the alarm must stay locked. */
    fun isInProtectionWindow(now: Long = System.currentTimeMillis()): Boolean {
        if (!protectApp) return false
        if (ringingSince > 0 && now - ringingSince < 3 * 3_600_000L) return true
        val next = nextAlarmMillis
        if (next <= 0 || protectHoursBefore <= 0) return false
        return next - now in 0..protectHoursBefore * 3_600_000L
    }
}
