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
    /** Which routine is running: a [com.sweak.qralarm.plus.routine.RoutineKind] key. */
    var routineKind: String
        get() = sp.getString("routine_kind", "morning") ?: "morning"
        set(v) = sp.edit(commit = true) { putString("routine_kind", v) }
    var routineStartedAt: Long
        get() = sp.getLong("routine_started", 0)
        set(v) = sp.edit(commit = true) { putLong("routine_started", v) }
    /** The alarm that started the morning routine; it rings again if a required scan is missed. */
    var routineAlarmId: Long
        get() = sp.getLong("routine_alarm", -1)
        set(v) = sp.edit(commit = true) { putLong("routine_alarm", v) }
    /** True while the running routine still has a code to scan before a deadline. */
    var routineLocked: Boolean
        get() = sp.getBoolean("routine_locked", false)
        set(v) = sp.edit(commit = true) { putBoolean("routine_locked", v) }
    /** The steps of the running routine, copied at its start so editing them cannot skip a scan. */
    var routineRunningJson: String?
        get() = sp.getString("routine_running", null)
        set(v) = sp.edit(commit = true) { putString("routine_running", v) }

    /** A morning routine still has a code to scan; the lock lapses 3 h after the routine started. */
    fun isRoutineLockActive(now: Long = System.currentTimeMillis()): Boolean =
        routineActive && routineLocked && now - routineStartedAt in 0 until 3 * 3_600_000L

    // Night routine
    var nightRoutineEnabled: Boolean
        get() = sp.getBoolean("night_enabled", false)
        set(v) = sp.edit { putBoolean("night_enabled", v) }
    var nightRoutineJson: String?
        get() = sp.getString("night_json", null)
        set(v) = sp.edit { putString("night_json", v) }
    /** Minute of the day the night routine starts, or -1 to start it with the bedtime heads-up. */
    var nightStartMinute: Int
        get() = sp.getInt("night_start", -1)
        set(v) = sp.edit { putInt("night_start", v) }
    var nightScheduledAt: Long
        get() = sp.getLong("night_scheduled", 0)
        set(v) = sp.edit { putLong("night_scheduled", v) }

    // App blocking during set hours, unlocked by scanning a code
    var blockEnabled: Boolean
        get() = sp.getBoolean("block_enabled", false)
        set(v) = sp.edit { putBoolean("block_enabled", v) }
    var blockStartMinute: Int
        get() = sp.getInt("block_start", 23 * 60)
        set(v) = sp.edit { putInt("block_start", v) }
    var blockEndMinute: Int
        get() = sp.getInt("block_end", 7 * 60)
        set(v) = sp.edit { putInt("block_end", v) }
    /** Block every app except the phone, the keyboard, the home screen and this app. */
    var blockAll: Boolean
        get() = sp.getBoolean("block_all", false)
        set(v) = sp.edit { putBoolean("block_all", v) }
    var blockedPackages: Set<String>
        get() = sp.getStringSet("blocked_pkgs", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("blocked_pkgs", v) }
    var unlockMinutes: Int
        get() = sp.getInt("unlock_min", 10)
        set(v) = sp.edit { putInt("unlock_min", v) }
    var unlockCode: String
        get() = sp.getString("unlock_code", "") ?: ""
        set(v) = sp.edit { putString("unlock_code", v) }
    var unlockedUntil: Long
        get() = sp.getLong("unlocked_until", 0)
        set(v) = sp.edit(commit = true) { putLong("unlocked_until", v) }

    /** True while [blockEnabled] and the clock is inside the blocking hours (which may span midnight). */
    fun isInBlockWindow(now: Long = System.currentTimeMillis()): Boolean {
        if (!blockEnabled) return false
        val calendar = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val minute = calendar.get(java.util.Calendar.HOUR_OF_DAY) * 60 + calendar.get(java.util.Calendar.MINUTE)
        val start = blockStartMinute
        val end = blockEndMinute
        return when {
            start == end -> false
            start < end -> minute in start until end
            else -> minute >= start || minute < end
        }
    }

    /** Last time the user tapped a routine button: proof of being awake for the wake-up check. */
    var lastUserActionAt: Long
        get() = sp.getLong("last_user_action", 0)
        set(v) = sp.edit { putLong("last_user_action", v) }

    // Wake-up check: some minutes after the alarm is dismissed, a tap proves the user is up
    var wakeCheckMinutes: Int
        get() = sp.getInt("wake_check_min", 5)
        set(v) = sp.edit { putInt("wake_check_min", v) }
    var wakeCheckAlarmId: Long
        get() = sp.getLong("wake_check_alarm", -1)
        set(v) = sp.edit(commit = true) { putLong("wake_check_alarm", v) }
    var wakeCheckDueAt: Long
        get() = sp.getLong("wake_check_due", 0)
        set(v) = sp.edit(commit = true) { putLong("wake_check_due", v) }
    var wakeCheckDeadline: Long
        get() = sp.getLong("wake_check_deadline", 0)
        set(v) = sp.edit(commit = true) { putLong("wake_check_deadline", v) }

    // Bedtime reminder
    var bedtimeEnabled: Boolean
        get() = sp.getBoolean("bedtime_enabled", true)
        set(v) = sp.edit { putBoolean("bedtime_enabled", v) }
    var sleepMinutes: Int
        get() = sp.getInt("sleep_min", 450)
        set(v) = sp.edit { putInt("sleep_min", v) }
    var bedtimeLeadMinutes: Int
        get() = sp.getInt("bedtime_lead_min", 30)
        set(v) = sp.edit { putInt("bedtime_lead_min", v) }
    var bedtimeScheduledFor: Long
        get() = sp.getLong("bedtime_for", 0)
        set(v) = sp.edit { putLong("bedtime_for", v) }

    // Mornings log
    var wakeLogJson: String?
        get() = sp.getString("wake_log", null)
        set(v) = sp.edit(commit = true) { putString("wake_log", v) }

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
        if (isWakeCheckPending(now)) return true
        if (isRoutineLockActive(now)) return true
        if (isInBlockWindow(now)) return true
        val next = nextAlarmMillis
        if (next <= 0 || protectHoursBefore <= 0) return false
        return next - now in 0..protectHoursBefore * 3_600_000L
    }

    /** A wake-up check is waiting to fire or waiting for its tap (stale values are ignored). */
    fun isWakeCheckPending(now: Long = System.currentTimeMillis()): Boolean {
        val due = wakeCheckDueAt
        val deadline = wakeCheckDeadline
        return (due > 0 && now < due + 10 * 60_000L) || (deadline > 0 && now < deadline + 10 * 60_000L)
    }
}
