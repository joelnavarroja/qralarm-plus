package com.sweak.qralarm.plus

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.sweak.qralarm.plus.focus.BlockPeriod
import com.sweak.qralarm.plus.focus.BlockSchedule
import com.sweak.qralarm.plus.focus.BlockSchedules
import com.sweak.qralarm.plus.focus.Pomodoro

/** Settings of Despertar Plus, kept apart from upstream's own storage. */
class PlusPrefs(context: Context) {

    private val sp: SharedPreferences = context.applicationContext
        .createDeviceProtectedStorageContext()
        .getSharedPreferences("despertar_plus", Context.MODE_PRIVATE)

    /** The first code in each chain is also the ordinary QRAlarm assignment. */
    fun chain(id: Long): String? = sp.getString("chain_$id", null)
    fun setChain(id: Long, json: String?) = sp.edit(commit = true) { putString("chain_$id", json) }

    var travelling: Boolean
        get() = sp.getBoolean("travelling", false)
        set(v) = sp.edit(commit = true) { putBoolean("travelling", v) }
    var travelCode: String?
        get() = sp.getString("travel_code", null)
        set(v) = sp.edit(commit = true) { putString("travel_code", v) }

    // Guards while the alarm rings
    var blockLeaveAlarm: Boolean
        get() = sp.getBoolean("block_leave", true)
        set(v) = sp.edit { putBoolean("block_leave", v) }
    var blockPowerMenu: Boolean
        get() = sp.getBoolean("block_power", true)
        set(v) = sp.edit { putBoolean("block_power", v) }
    /** The camera flash blinks while the alarm rings. */
    var alarmFlash: Boolean
        get() = sp.getBoolean("alarm_flash", true)
        set(v) = sp.edit { putBoolean("alarm_flash", v) }
    /** While it rings the screen brightens like a sunrise, then pulses. */
    var alarmBrightness: Boolean
        get() = sp.getBoolean("alarm_brightness", true)
        set(v) = sp.edit { putBoolean("alarm_brightness", v) }
    /** While it rings the volume swells and ebbs (never below 70 %). */
    var alarmVolumeWaves: Boolean
        get() = sp.getBoolean("alarm_volume_waves", true)
        set(v) = sp.edit { putBoolean("alarm_volume_waves", v) }
    /** Rewards whose half-way moment was shown: "id/since". */
    /** Rewards («id/since») whose «conseguido» moment was shown. */
    var rewardRevealed: Set<String>
        get() = sp.getStringSet("reward_revealed", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("reward_revealed", v) }
    var rewardHalfShown: Set<String>
        get() = sp.getStringSet("reward_half", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("reward_half", v) }
    /** The weekly reviews (stats/WeeklyReview.kt), as JSON. */
    var weeklyReviewsJson: String?
        get() = sp.getString("weekly_reviews", null)
        set(v) = sp.edit(commit = true) { putString("weekly_reviews", v) }
    /** The day ("yyyy-MM-dd") whose «¡Día ganado!» was already celebrated. */
    var dayWonShown: String
        get() = sp.getString("day_won_shown", "") ?: ""
        set(v) = sp.edit { putString("day_won_shown", v) }
    /** The app's colours by day (ui/Themes.kt) and whether they follow the sky. */
    var themeKey: String
        get() = sp.getString("theme", "calm") ?: "calm"
        set(v) = sp.edit { putString("theme", v) }
    var skyFollow: Boolean
        get() = sp.getBoolean("sky_follow", true)
        set(v) = sp.edit { putBoolean("sky_follow", v) }
    /** While it rings: random, irregular vibration (guard/AlarmChaos.kt). */
    var alarmRandomVibration: Boolean
        get() = sp.getBoolean("alarm_random_vib", true)
        set(v) = sp.edit { putBoolean("alarm_random_vib", v) }
    /** While it rings: random colour flashes over the screen. */
    var alarmScreenStrobe: Boolean
        get() = sp.getBoolean("alarm_strobe", true)
        set(v) = sp.edit { putBoolean("alarm_strobe", v) }
    /** After this long ringing (0 = never) QRAlarm's tone gives way to [alarmSecondTone]. */
    var alarmSecondToneAfterSeconds: Int
        get() = sp.getInt("alarm_tone2_after", 120)
        set(v) = sp.edit { putInt("alarm_tone2_after", v) }
    var alarmSecondTone: String
        get() = sp.getString("alarm_tone2", "air_horn") ?: "air_horn"
        set(v) = sp.edit { putString("alarm_tone2", v) }
    /** Alarms set to rise gradually once (Joel asked for it): not done again, so a later choice stays. */
    var gentleRaised: Boolean
        get() = sp.getBoolean("gentle_raised", false)
        set(v) = sp.edit { putBoolean("gentle_raised", v) }
    /**
     * Seconds the alarm sound stops after pressing «Detener» to go and scan (vibration and flash
     * go on); 0 = it keeps ringing. Despertar's own, in place of QRAlarm's per-alarm mute (≥ 15 s).
     */
    /**
     * The longest «Bloqueo de cancelación» of any alarm, in minutes: up to this long before it the
     * alarm can still be changed (a late night: move it or switch it off). Default 2 h.
     */
    var alarmEditLockMinutes: Int
        get() = sp.getInt("alarm_edit_lock_min", 120)
        set(v) = sp.edit { putInt("alarm_edit_lock_min", v) }
    var scanMuteSeconds: Int
        get() = sp.getInt("scan_mute_s", 8)
        set(v) = sp.edit { putInt("scan_mute_s", v) }

    /** Wake-up challenges: after the code, Despertar keeps ringing until they are done. */
    var missionEnabled: Boolean
        get() = sp.getBoolean("mission_on", true)
        set(v) = sp.edit { putBoolean("mission_on", v) }
    var missionSquats: Int
        get() = sp.getInt("mission_squats", 15)
        set(v) = sp.edit { putInt("mission_squats", v) }
    /** Push-ups to do after the code (0 = none), counted with the configured vision provider. */
    var missionPushups: Int
        get() = sp.getInt("mission_pushups", 0)
        set(v) = sp.edit { putInt("mission_pushups", v) }
    var missionPushupsSkipped: Boolean
        get() = sp.getBoolean("mission_pushups_skipped", false)
        set(v) = sp.edit { putBoolean("mission_pushups_skipped", v) }
    var missionPushupsDone: Int
        get() = sp.getInt("mission_pushups_done", 0)
        set(v) = sp.edit { putInt("mission_pushups_done", v) }
    var missionHamstrings: Int
        get() = sp.getInt("mission_hamstrings", 0).coerceIn(0, 60)
        set(v) = sp.edit { putInt("mission_hamstrings", v) }
    var missionHamstringsSkipped: Boolean
        get() = sp.getBoolean("mission_hamstrings_skipped", false)
        set(v) = sp.edit { putBoolean("mission_hamstrings_skipped", v) }
    var missionHamstringsDone: Int
        get() = sp.getInt("mission_hamstrings_done", 0)
        set(v) = sp.edit { putInt("mission_hamstrings_done", v) }
    var missionLight: Boolean
        get() = sp.getBoolean("mission_light", true)
        set(v) = sp.edit { putBoolean("mission_light", v) }
    var missionWater: Boolean
        get() = sp.getBoolean("mission_water", true)
        set(v) = sp.edit { putBoolean("mission_water", v) }
    /** The code stuck by the washbasin: scanned after cold water on the face. */
    var missionWaterCode: String?
        get() = sp.getString("mission_water_code", null)
        set(v) = sp.edit { putString("mission_water_code", v) }
    /** The challenges under way (0 = none), and how far they got. */
    var missionSince: Long
        get() = sp.getLong("mission_since", 0L)
        set(v) = sp.edit { putLong("mission_since", v) }
    var missionAlarmId: Long
        get() = sp.getLong("mission_alarm", -1L)
        set(v) = sp.edit { putLong("mission_alarm", v) }
    var missionTest: Boolean
        get() = sp.getBoolean("mission_test", false)
        set(v) = sp.edit { putBoolean("mission_test", v) }
    var missionSquatsDone: Int
        get() = sp.getInt("mission_squats_done", 0)
        set(v) = sp.edit { putInt("mission_squats_done", v) }
    var missionLightDone: Boolean
        get() = sp.getBoolean("mission_light_done", false)
        set(v) = sp.edit { putBoolean("mission_light_done", v) }
    var missionWaterDone: Boolean
        get() = sp.getBoolean("mission_water_done", false)
        set(v) = sp.edit { putBoolean("mission_water_done", v) }
    /** «Silenciar» during the challenges: how long each silence lasts and how many there are. */
    var missionMuteSeconds: Int
        get() = sp.getInt("mission_mute_s", 60)
        set(v) = sp.edit { putInt("mission_mute_s", v) }
    var missionMaxMutes: Int
        get() = sp.getInt("mission_max_mutes", 3)
        set(v) = sp.edit { putInt("mission_max_mutes", v) }
    /** Extra challenges for the mind ([com.sweak.qralarm.plus.wake.WakeMission.Extra] keys), and the ones done. */
    var missionExtras: Set<String>
        get() = sp.getStringSet("mission_extras", null) ?: setOf("gratitude", "breath", "glass")
        set(v) = sp.edit { putStringSet("mission_extras", v) }
    /** Reasons: why things were not done (and what helped), as JSON. */
    var reasonsJson: String?
        get() = sp.getString("reasons_json", null)
        set(v) = sp.edit { putString("reasons_json", v) }
    /** Every piece of «Haz tuya la app» was done once: celebrated, the card is gone. */
    var madeItYours: Boolean
        get() = sp.getBoolean("made_it_yours", false)
        set(v) = sp.edit { putBoolean("made_it_yours", v) }
    /** The glass of cold water was added to the challenges once (Joel asked for it). */
    var glassAdded: Boolean
        get() = sp.getBoolean("glass_added", false)
        set(v) = sp.edit { putBoolean("glass_added", v) }
    var missionExtrasDone: Set<String>
        get() = sp.getStringSet("mission_extras_done", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("mission_extras_done", v) }
    var missionMutesUsed: Int
        get() = sp.getInt("mission_mutes", 0)
        set(v) = sp.edit { putInt("mission_mutes", v) }
    /** Silences taken on [hushDay] (epoch day): shared by the ringing alarm and the challenges. */
    var hushDay: Long
        get() = sp.getLong("hush_day", -1L)
        set(v) = sp.edit { putLong("hush_day", v) }
    var hushUsed: Int
        get() = sp.getInt("hush_used", 0)
        set(v) = sp.edit { putInt("hush_used", v) }
    /** The spare code, kept somewhere else: it stands in for any lost code, a few times a month. */
    var backupCode: String?
        get() = sp.getString("backup_code", null)
        set(v) = sp.edit { putString("backup_code", v) }
    /** When the spare code was used (millis). */
    var backupUses: Set<String>
        get() = sp.getStringSet("backup_uses", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("backup_uses", v) }
    /** QRAlarm's own per-alarm mute was switched off once, so only [scanMuteSeconds] applies. */
    var scanMuteMigrated: Boolean
        get() = sp.getBoolean("scan_mute_migrated", false)
        set(v) = sp.edit { putBoolean("scan_mute_migrated", v) }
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
    /** Hours before the alarm the app is protected; -1 = always (uninstall, force stop, the guard). */
    var protectHoursBefore: Int
        get() = sp.getInt("protect_hours", -1)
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
    /** The current step waits for its own time (night routine) until this moment; 0 = it is on. */
    var routineWaitUntil: Long
        get() = sp.getLong("routine_wait_until", 0)
        set(v) = sp.edit { putLong("routine_wait_until", v) }
    /** When the current step started (or its wait began): a routine is stale hours after this. */
    var routineTouchedAt: Long
        get() = sp.getLong("routine_touched_at", 0)
        set(v) = sp.edit { putLong("routine_touched_at", v) }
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
    /** The running routine is paused since then; 0 = it is going. */
    var routinePausedAt: Long
        get() = sp.getLong("routine_paused_at", 0)
        set(v) = sp.edit(commit = true) { putLong("routine_paused_at", v) }
    /** Time the paused step's timer still had left, in ms (0 = a step with no timer). */
    var routinePausedLeft: Long
        get() = sp.getLong("routine_paused_left", 0)
        set(v) = sp.edit(commit = true) { putLong("routine_paused_left", v) }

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
    /** The blocking periods, like alarms. Before them there was a single nightly window: it becomes the first. */
    var blockSchedules: List<BlockSchedule>
        get() {
            val raw = sp.getString("block_schedules", null) ?: return legacySchedules()
            if (raw != cachedRaw) {
                cachedSchedules = BlockSchedules.decode(raw) ?: emptyList()
                cachedRaw = raw
            }
            return cachedSchedules
        }
        set(v) = sp.edit(commit = true) { putString("block_schedules", BlockSchedules.encode(v)) }

    /** Kept separate from editable schedules so saving a form cannot restart a session. */
    fun modeStart(id: String) = sp.getLong("mode_start_$id", 0L)
    fun startMode(id: String, trusted: Long) = sp.edit { putLong("mode_start_$id", trusted) }

    private fun legacySchedules() = listOf(
        BlockSchedule(
            id = "legacy",
            name = "Noche",
            startMinute = sp.getInt("block_start", 23 * 60),
            endMinute = sp.getInt("block_end", 7 * 60),
            blockAll = sp.getBoolean("block_all", false),
            packages = sp.getStringSet("blocked_pkgs", emptySet()) ?: emptySet()
        )
    )

    /** Minutes before a block starts during which the settings are already locked (0 = none). */
    var blockLockBeforeMinutes: Int
        get() = sp.getInt("block_lock_before_min", 30)
        set(v) = sp.edit { putInt("block_lock_before_min", v) }

    /** A block about to start (its settings are locked already) and when it starts, or null. */
    fun upcomingBlock(now: Long = System.currentTimeMillis()): Pair<BlockSchedule, Long>? {
        if (!blockEnabled) return null
        val window = blockLockBeforeMinutes * 60_000L
        return blockSchedules.firstNotNullOfOrNull { s -> BlockSchedules.startWithin(s, this, now, window)?.let { s to it } }
    }

    /** The blocks in force now: the schedules (unless [blockEnabled] is off) and a running pomodoro. */
    fun activeBlocks(now: Long = System.currentTimeMillis()): List<BlockPeriod> {
        val scheduled = if (!blockEnabled) emptyList() else blockSchedules.mapNotNull { BlockSchedules.periodAt(it, this, now) }
        val focus = Pomodoro.period(this, now) ?: return scheduled
        return scheduled + focus
    }

    // Pomodoro: focus and breaks; the focus blocks distracting apps.
    /** Background sound while a pomodoro grows (mind/Soundscape.Ambient ordinal; 0 = silence). */
    var focusAmbient: Int
        get() = sp.getInt("focus_ambient", 1)
        set(v) = sp.edit { putInt("focus_ambient", v) }
    var focusMinutes: Int
        get() = sp.getInt("focus_min", 25)
        set(v) = sp.edit { putInt("focus_min", v) }
    var shortBreakMinutes: Int
        get() = sp.getInt("focus_short_break", 5)
        set(v) = sp.edit { putInt("focus_short_break", v) }
    var longBreakMinutes: Int
        get() = sp.getInt("focus_long_break", 15)
        set(v) = sp.edit { putInt("focus_long_break", v) }
    /** Pomodoros in a cycle: the break after the last one is the long one. */
    var focusRoundsBeforeLong: Int
        get() = sp.getInt("focus_rounds", 4)
        set(v) = sp.edit { putInt("focus_rounds", v) }
    var focusDailyGoal: Int
        get() = sp.getInt("focus_goal", 8)
        set(v) = sp.edit { putInt("focus_goal", v) }
    /** After a short break the next pomodoro starts by itself. */
    var focusAutoContinue: Boolean
        get() = sp.getBoolean("focus_auto", false)
        set(v) = sp.edit { putBoolean("focus_auto", v) }
    /** What a pomodoro blocks: [Pomodoro.BLOCK_NONE], [Pomodoro.BLOCK_APPS] or [Pomodoro.BLOCK_ALL]. */
    var focusBlockMode: String
        get() = sp.getString("focus_block", Pomodoro.BLOCK_APPS) ?: Pomodoro.BLOCK_APPS
        set(v) = sp.edit { putString("focus_block", v) }
    /** Apps a pomodoro blocks; until chosen, the apps of the blocking schedules. */
    var focusPackages: Set<String>
        get() = sp.getStringSet("focus_pkgs", null) ?: blockSchedules.flatMap { it.packages }.toSet()
        set(v) = sp.edit { putStringSet("focus_pkgs", v) }
    /** Flowers grown in all time (the log keeps only 60 days); -1 until the first one. */
    /** The focus ending now was finished by hand («Ya está, cuéntala»). */
    var focusManualNext: Boolean
        get() = sp.getBoolean("focus_manual_next", false)
        set(v) = sp.edit { putBoolean("focus_manual_next", v) }
    var focusPlants: Int
        get() = sp.getInt("focus_plants", -1)
        set(v) = sp.edit { putInt("focus_plants", v) }
    /** Giving up a pomodoro needs the unlock code. */
    var focusStrict: Boolean
        get() = sp.getBoolean("focus_strict", true)
        set(v) = sp.edit { putBoolean("focus_strict", v) }
    var focusPhase: String
        get() = sp.getString("focus_phase", Pomodoro.IDLE) ?: Pomodoro.IDLE
        set(v) = sp.edit(commit = true) { putString("focus_phase", v) }
    /** Trusted millis. */
    var focusPhaseStartedAt: Long
        get() = sp.getLong("focus_started", 0)
        set(v) = sp.edit(commit = true) { putLong("focus_started", v) }
    /** Trusted millis: a clock set forward does not shorten a pomodoro. */
    var focusPhaseEndsAt: Long
        get() = sp.getLong("focus_ends", 0)
        set(v) = sp.edit(commit = true) { putLong("focus_ends", v) }
    /** Number of the current (or last) pomodoro in its cycle, from 1. */
    var focusRound: Int
        get() = sp.getInt("focus_round", 0)
        set(v) = sp.edit(commit = true) { putInt("focus_round", v) }
    /** Trusted millis the last pomodoro or break ended; a pomodoro soon after continues the cycle. */
    var focusLastEndAt: Long
        get() = sp.getLong("focus_last_end", 0)
        set(v) = sp.edit(commit = true) { putLong("focus_last_end", v) }
    var focusTask: String
        get() = sp.getString("focus_task", "") ?: ""
        set(v) = sp.edit(commit = true) { putString("focus_task", v) }
    /** The goal of the day plan the pomodoro is for, or "". */
    var focusGoalId: String
        get() = sp.getString("focus_goal_id", "") ?: ""
        set(v) = sp.edit(commit = true) { putString("focus_goal_id", v) }
    var focusLogJson: String?
        get() = sp.getString("focus_log", null)
        set(v) = sp.edit(commit = true) { putString("focus_log", v) }

    // Day plan: three goals a day, each with an optional time.
    var planJson: String?
        get() = sp.getString("plan_json", null)
        set(v) = sp.edit(commit = true) { putString("plan_json", v) }
    /** Wall-clock time of the goal reminder that is set, -1 to set it again. */
    var planReminderAt: Long
        get() = sp.getLong("plan_reminder_at", -1)
        set(v) = sp.edit { putLong("plan_reminder_at", v) }
    /** The first day (yyyy-MM-dd) the wins were counted. */
    var winsSince: String
        get() = sp.getString("wins_since", "") ?: ""
        set(v) = sp.edit { putString("wins_since", v) }
    /** The first day «Palabra dada» counted as a win: older days are not judged by it. */
    var wordWinsSince: String
        get() = sp.getString("word_wins_since", "") ?: ""
        set(v) = sp.edit { putString("word_wins_since", v) }
    /** Days (yyyy-MM-dd) whose night routine was finished, for the day's wins. */
    var nightDoneDays: Set<String>
        get() = sp.getStringSet("night_done_days", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("night_done_days", v) }
    /** When the night routine was last finished: from then until the alarm, reminders make no noise. */
    var nightDoneAt: Long
        get() = sp.getLong("night_done_at", 0)
        set(v) = sp.edit { putLong("night_done_at", v) }
    /** When «Me voy» was tapped on a step out of home (the gym): from then on, it waits for you to be back. */
    var routineAwayAt: Long
        get() = sp.getLong("routine_away_at", 0)
        set(v) = sp.edit { putLong("routine_away_at", v) }
    /** Wins with one single thing missing, marked as «casi»: "day/KIND" (stats/Wins.kt). */
    var almostWins: Set<String>
        get() = sp.getStringSet("almost_wins", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("almost_wins", v) }
    /** Day the morning routine was finished before the alarm rang: that morning counts it done. */
    var earlyMorningDone: String
        get() = sp.getString("early_morning_done", "") ?: ""
        set(v) = sp.edit { putString("early_morning_done", v) }

    // Mind: quotes, "Mi código", celebrations and their moments.
    var quotesEnabled: Boolean
        get() = sp.getBoolean("quotes_enabled", true)
        set(v) = sp.edit { putBoolean("quotes_enabled", v) }
    /** Every version of "Mi código" ever saved, as JSON: nothing is overwritten. */
    var creedJson: String?
        get() = sp.getString("creed_json", null)
        set(v) = sp.edit { putString("creed_json", v) }
    var guidesMigrated: Boolean
        get() = sp.getBoolean("guides_migrated", false)
        set(v) = sp.edit(commit = true) { putBoolean("guides_migrated", v) }
    /** Affirmations (mind/Practice.kt): one per line. */
    var affirmationsText: String
        get() = sp.getString("affirmations", "").orEmpty()
        set(v) = sp.edit { putString("affirmations", v) }
    /** Gratitude journal (mind/Practice.kt), as JSON. */
    var gratitudeJson: String?
        get() = sp.getString("gratitude_json", null)
        set(v) = sp.edit(commit = true) { putString("gratitude_json", v) }
    /** Last breathing pattern and practice length chosen. */
    var breathPattern: Int
        get() = sp.getInt("breath_pattern", 0)
        set(v) = sp.edit { putInt("breath_pattern", v) }
    var practiceMinutes: Int
        get() = sp.getInt("practice_min", 5)
        set(v) = sp.edit { putInt("practice_min", v) }
    /** The practices' background sound (mind/Soundscape.Ambient ordinal) and guiding vibrations. */
    var practiceAmbient: Int
        get() = sp.getInt("practice_ambient", 4)
        set(v) = sp.edit { putInt("practice_ambient", v) }
    /** The user's own song for the practices (a content Uri, kept readable). */
    var practiceSong: String?
        get() = sp.getString("practice_song", null)
        set(v) = sp.edit { putString("practice_song", v) }
    var practiceHaptics: Boolean
        get() = sp.getBoolean("practice_haptics", true)
        set(v) = sp.edit { putBoolean("practice_haptics", v) }
    /** Practices done: "yyyy-MM-dd/key". */
    var practiceDays: Set<String>
        get() = sp.getStringSet("practice_days", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("practice_days", v) }
    /** "Palabra dada": the commitments (mind/Word.kt), as JSON. */
    var wordJson: String?
        get() = sp.getString("word_json", null)
        set(v) = sp.edit(commit = true) { putString("word_json", v) }
    /** Commitments done: "yyyy-MM-dd/id" (daily) or "wyyyy-MM-dd/id" (weekly, its Monday). */
    var wordDone: Set<String>
        get() = sp.getStringSet("word_done", null) ?: emptySet()
        set(v) = sp.edit(commit = true) { putStringSet("word_done", v) }
    /** Times "Mi código" was read or written: "yyyy-MM-dd/m" (morning) or "/n" (night). */
    var creedDays: Set<String>
        get() = sp.getStringSet("creed_days", null) ?: emptySet()
        set(v) = sp.edit { putStringSet("creed_days", v) }
    var celebrate: Boolean
        get() = sp.getBoolean("celebrate", true)
        set(v) = sp.edit { putBoolean("celebrate", v) }
    var momentsJson: String?
        get() = sp.getString("moments_json", null)
        set(v) = sp.edit { putString("moments_json", v) }
    /** "Kalimba · 80 % · vibración", for the home screen (read from the next alarm). */
    var alarmSoundSummary: String
        get() = sp.getString("alarm_sound_summary", "") ?: ""
        set(v) = sp.edit { putString("alarm_sound_summary", v) }
    /** A notification at the time of each goal. */
    var planRemind: Boolean
        get() = sp.getBoolean("plan_remind", true)
        set(v) = sp.edit { putBoolean("plan_remind", v) }
    /** At a goal's time, a full-screen reminder (like an alarm) instead of a notification only. */
    var planFullScreen: Boolean
        get() = sp.getBoolean("plan_full_screen", true)
        set(v) = sp.edit { putBoolean("plan_full_screen", v) }
    /** Minutes before a goal's time for a heads-up (0 = none). */
    var planLeadMinutes: Int
        get() = sp.getInt("plan_lead", 10)
        set(v) = sp.edit { putInt("plan_lead", v) }
    /** The evening review: how the day went, and plan tomorrow. */
    var planReview: Boolean
        get() = sp.getBoolean("plan_review", true)
        set(v) = sp.edit { putBoolean("plan_review", v) }
    /** How each night was slept (day key → bad/so/good), from the morning question. */
    var sleepJson: String?
        get() = sp.getString("sleep_json", null)
        set(v) = sp.edit { putString("sleep_json", v) }
    /** The three-line journal, one entry per evening. */
    var journalJson: String?
        get() = sp.getString("journal_json", null)
        set(v) = sp.edit { putString("journal_json", v) }
    /** The evening review asks for the journal (at [planReviewMinute]). */
    var journalEnabled: Boolean
        get() = sp.getBoolean("journal_enabled", true)
        set(v) = sp.edit { putBoolean("journal_enabled", v) }
    /** First evening the journal counted as a win: older ones are not judged by it. */
    var journalSince: String
        get() = sp.getString("journal_since", "") ?: ""
        set(v) = sp.edit { putString("journal_since", v) }
    var planReviewMinute: Int
        get() = sp.getInt("plan_review_min", 21 * 60)
        set(v) = sp.edit { putInt("plan_review_min", v) }
    /** Wall-clock time of the review that is set, -1 to set it again. */
    var planReviewAt: Long
        get() = sp.getLong("plan_review_at", -1)
        set(v) = sp.edit { putLong("plan_review_at", v) }
    /** The day (yyyy-MM-dd) on which what yesterday left undone was let go (plan/Leftovers.kt). */
    var leftoversClosedDay: String
        get() = sp.getString("leftovers_closed_day", "") ?: ""
        set(v) = sp.edit { putString("leftovers_closed_day", v) }

    /** The day (yyyy-MM-dd) whose review was already shown. */
    var planReviewDay: String
        get() = sp.getString("plan_review_day", "") ?: ""
        set(v) = sp.edit { putString("plan_review_day", v) }

    var unlockMinutes: Int
        get() = sp.getInt("unlock_min", 10)
        set(v) = sp.edit { putInt("unlock_min", v) }
    var unlockCode: String
        get() = sp.getString("unlock_code", "") ?: ""
        set(v) = sp.edit { putString("unlock_code", v) }
    var unlockedUntil: Long
        get() = sp.getLong("unlocked_until", 0)
        set(v) = sp.edit(commit = true) { putLong("unlocked_until", v) }
    /** Seconds the block screen makes you wait before you can scan the unlock code. */
    var unlockWaitSeconds: Int
        get() = sp.getInt("unlock_wait_s", 30)
        set(v) = sp.edit { putInt("unlock_wait_s", v) }
    /** Unlocks allowed per blocking night; 0 means no limit. */
    var unlocksPerNight: Int
        get() = sp.getInt("unlocks_per_night", 2)
        set(v) = sp.edit { putInt("unlocks_per_night", v) }
    var unlocksUsed: Int
        get() = sp.getInt("unlocks_used", 0)
        set(v) = sp.edit(commit = true) { putInt("unlocks_used", v) }
    /** Start (trusted millis, rounded to the minute) of the blocking night [unlocksUsed] belongs to. */
    var unlocksNight: Long
        get() = sp.getLong("unlocks_night", 0)
        set(v) = sp.edit(commit = true) { putLong("unlocks_night", v) }

    // Trusted clock: a time set by hand does not move the blocking or protection hours.
    /** Real time minus the phone's clock, measured when the clock was changed by hand. */
    var clockOffset: Long
        get() = sp.getLong("clock_offset", 0)
        set(v) = sp.edit(commit = true) { putLong("clock_offset", v) }
    var clockAnchorWall: Long
        get() = sp.getLong("clock_anchor_wall", 0)
        set(v) = sp.edit { putLong("clock_anchor_wall", v) }
    var clockAnchorElapsed: Long
        get() = sp.getLong("clock_anchor_elapsed", 0)
        set(v) = sp.edit { putLong("clock_anchor_elapsed", v) }
    /** Alarms (enabled, with a code) whose QRAlarm "cancel lock" is off; written by the guard. */
    var alarmsWithoutCancelLock: Int
        get() = sp.getInt("alarms_no_lock", 0)
        set(v) = sp.edit { putInt("alarms_no_lock", v) }

    /** The phone's clock corrected by [clockOffset]. */
    fun trustedNow(): Long = System.currentTimeMillis() + clockOffset

    /** True while a blocking period is in force (by the trusted clock). */
    fun isInBlockWindow(now: Long = System.currentTimeMillis()): Boolean = activeBlocks(now).isNotEmpty()

    /** Last time the user tapped a routine button: proof of being awake for the wake-up check. */
    var lastUserActionAt: Long
        get() = sp.getLong("last_user_action", 0)
        set(v) = sp.edit { putLong("last_user_action", v) }

    // Wake-up check: some minutes after the alarm is dismissed, a tap proves the user is up
    var trialStarted: Long
        get() = sp.getLong("wake_trial_start", 0)
        set(v) = sp.edit { putLong("wake_trial_start", v) }
    var trialStopped: Long
        get() = sp.getLong("wake_trial_stop", 0)
        set(v) = sp.edit { putLong("wake_trial_stop", v) }
    var trialPhoto: Boolean
        get() = sp.getBoolean("wake_trial_photo", false)
        set(v) = sp.edit { putBoolean("wake_trial_photo", v) }
    var trialCheck: Boolean
        get() = sp.getBoolean("wake_trial_check", false)
        set(v) = sp.edit { putBoolean("wake_trial_check", v) }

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
    /** "alarm": counted back from the next alarm; "fixed": a time for each night of the week. */
    var bedtimeMode: String
        get() = sp.getString("bedtime_mode", "alarm") ?: "alarm"
        set(v) = sp.edit { putString("bedtime_mode", v) }
    /** Minutes it takes to fall asleep, added in front of the hours of sleep. */
    var fallAsleepMinutes: Int
        get() = sp.getInt("fall_asleep_min", 15)
        set(v) = sp.edit { putInt("fall_asleep_min", v) }
    /** Fixed bedtime of each night, Monday first (minutes of the day; before 06:00 is after midnight). */
    var bedtimeDayMinutes: List<Int>
        get() = sp.getString("bedtime_days_min", null)?.split(',')?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 7 } ?: List(7) { 23 * 60 }
        set(v) = sp.edit { putString("bedtime_days_min", v.joinToString(",")) }
    /** Nights with a fixed bedtime: Monday = bit 0 … Sunday = bit 6. */
    var bedtimeDaysMask: Int
        get() = sp.getInt("bedtime_days_mask", 0b1111111)
        set(v) = sp.edit { putInt("bedtime_days_mask", v) }

    // Mornings log
    var wakeLogJson: String?
        get() = sp.getString("wake_log", null)
        set(v) = sp.edit(commit = true) { putString("wake_log", v) }
    /** Wake-up game: highest tier won per medal ("id" → tier), kept even if old mornings roll off. */
    var wakeMedalsJson: String?
        get() = sp.getString("wake_medals", null)
        set(v) = sp.edit(commit = true) { putString("wake_medals", v) }

    /** Rewards promised for days won (stats/Rewards). */
    var rewardsJson: String?
        get() = sp.getString("rewards_json", null)
        set(v) = sp.edit(commit = true) { putString("rewards_json", v) }

    /** Each settled day: W won, M missed, - nothing counted. */
    var dayLedgerJson: String?
        get() = sp.getString("day_ledger", null)
        set(v) = sp.edit { putString("day_ledger", v) }

    /** Rewards already enjoyed (text, euros, when). */
    var rewardsHistoryJson: String?
        get() = sp.getString("rewards_history", null)
        set(v) = sp.edit(commit = true) { putString("rewards_history", v) }

    var bestRun: Int
        get() = sp.getInt("best_run", 0)
        set(v) = sp.edit { putInt("best_run", v) }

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
    /** When an alarm was made to ring again (wake-up check, routine, reboot): capped. */
    var reRings: List<Long>
        get() = sp.getString("re_rings", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        set(v) = sp.edit(commit = true) { putString("re_rings", v.joinToString(",")) }
    /** MorningDiary: what happened around the alarm, as [[at, text], …]. */
    var morningDiaryJson: String?
        get() = sp.getString("morning_diary", null)
        set(v) = sp.edit { putString("morning_diary", v) }
    var ringingSince: Long
        get() = sp.getLong("ringing_since", 0)
        set(v) = sp.edit(commit = true) { putLong("ringing_since", v) }

    /** True while settings that could be used to escape the alarm must stay locked. */
    fun isInProtectionWindow(now: Long = System.currentTimeMillis()): Boolean =
        isAlarmLocked(now) || (protectApp && isInBlockWindow(now))

    /**
     * Only the alarm's own hours (near it, ringing, the wake-up check, a locked routine): the
     * alarm's settings lock then, not during a block of apps, which has nothing to do with them.
     */
    fun isAlarmLocked(now: Long = System.currentTimeMillis()): Boolean {
        if (!protectApp) return false
        if (ringingSince > 0 && now - ringingSince < 3 * 3_600_000L) return true
        // The challenges after the code are still the alarm: nothing gets easier until they are done.
        if (missionSince > 0 && !missionTest && now - missionSince < 31 * 60_000L) return true
        if (isWakeCheckPending(now)) return true
        if (isRoutineLockActive(now)) return true
        val next = nextAlarmMillis
        if (next <= 0 || protectHoursBefore <= 0) return false
        // The alarm is due at a real moment, so compare with the real time, not a clock set back:
        return next - (now + clockOffset) in 0..protectHoursBefore * 3_600_000L ||
            next - now in 0..protectHoursBefore * 3_600_000L
    }

    // Backup (backup/Backup.kt)
    var lastBackupAt: Long
        get() = sp.getLong("backup_at", 0)
        set(v) = sp.edit { putLong("backup_at", v) }
    /** A backup was just restored: the next start re-arms every alarm. */
    var restorePending: Boolean
        get() = sp.getBoolean("restore_pending", false)
        set(v) = sp.edit(commit = true) { putBoolean("restore_pending", v) }

    // Reminders that ring like an alarm (alert/AlarmLike.kt)
    /** Times an unanswered reminder rings again (0 = never). */
    var reminderRepeats: Int
        get() = sp.getInt("remind_repeats", 3)
        set(v) = sp.edit { putInt("remind_repeats", v) }
    var reminderRepeatMinutes: Int
        get() = sp.getInt("remind_repeat_min", 5)
        set(v) = sp.edit { putInt("remind_repeat_min", v) }
    /** Starts soft and rises to full volume. */
    var reminderCrescendo: Boolean
        get() = sp.getBoolean("remind_crescendo", true)
        set(v) = sp.edit { putBoolean("remind_crescendo", v) }

    var guardReminders: Boolean
        get() = sp.getBoolean("guard_reminders", true)
        set(v) = sp.edit { putBoolean("guard_reminders", v) }
    /** The last minute the protection was on (guard/GuardWatch.kt). */
    var guardSeenAt: Long
        get() = sp.getLong("guard_seen_at", 0)
        set(v) = sp.edit { putLong("guard_seen_at", v) }
    /** Its loss is already in the diary; until it is on again. */
    var guardLossLogged: Boolean
        get() = sp.getBoolean("guard_loss_logged", false)
        set(v) = sp.edit { putBoolean("guard_loss_logged", v) }
    /** The alarm already warned about for having no protection. */
    var guardWarnedFor: Long
        get() = sp.getLong("guard_warned_for", 0)
        set(v) = sp.edit { putLong("guard_warned_for", v) }

    // Pause before distracting apps (focus/PauseGate.kt)
    var pauseEnabled: Boolean
        get() = sp.getBoolean("pause_enabled", false)
        set(v) = sp.edit { putBoolean("pause_enabled", v) }
    val pauseExcluded: Set<String>
        get() = sp.getStringSet("pause_excluded", emptySet()).orEmpty()

    private val selectedForPause: Set<String>
        get() = sp.getStringSet("pause_pkgs", emptySet()).orEmpty()

    // Keep the original selection hidden during an exception so restoring also works for
    // apps paused only by a schedule. Explicitly ticking an app cancels its exception.
    var pausePkgs: Set<String>
        get() = selectedForPause - pauseExcluded
        set(v) {
            val hidden = pauseExcluded - v
            sp.edit {
                putStringSet("pause_pkgs", v + selectedForPause.intersect(hidden))
                putStringSet("pause_excluded", hidden)
            }
        }

    fun excludeFromPause(pkg: String, exclude: Boolean) {
        sp.edit { putStringSet("pause_excluded", if (exclude) pauseExcluded + pkg else pauseExcluded - pkg) }
    }
    var pauseSeconds: Int
        get() = sp.getInt("pause_s", 10)
        set(v) = sp.edit { putInt("pause_s", v) }
    /** After going through the pause, the app opens freely for this long. */
    var pauseGraceMinutes: Int
        get() = sp.getInt("pause_grace_min", 10)
        set(v) = sp.edit { putInt("pause_grace_min", v) }
    /** JSON log of pauses: kept apps closed vs opened anyway (stats). */
    var pauseLog: String?
        get() = sp.getString("pause_log", null)
        set(v) = sp.edit { putString("pause_log", v) }

    // Apps with a time limit (focus/AppLimit.kt)
    var limitEnabled: Boolean
        get() = sp.getBoolean("limit_enabled", false)
        set(v) = sp.edit { putBoolean("limit_enabled", v) }
    var limitPkgs: Set<String>
        get() = sp.getStringSet("limit_pkgs", emptySet()) ?: emptySet()
        set(v) = sp.edit { putStringSet("limit_pkgs", v) }
    /** When the chosen time is over, the app stays closed this long. */
    var limitRestMinutes: Int
        get() = sp.getInt("limit_rest_min", 10)
        set(v) = sp.edit { putInt("limit_rest_min", v) }
    /** The time picked last, offered first next time. */
    var limitLastMinutes: Int
        get() = sp.getInt("limit_last_min", 10)
        set(v) = sp.edit { putInt("limit_last_min", v) }
    /** JSON {pkg: [free until, rest until]} by the trusted clock. */
    var limitSessions: String?
        get() = sp.getString("limit_sessions", null)
        set(v) = sp.edit(commit = true) { putString("limit_sessions", v) }
    /** JSON {"yyyy-MM-dd": {pkg: millis in front}}, last 14 days. */
    var limitUsage: String?
        get() = sp.getString("limit_usage", null)
        set(v) = sp.edit { putString("limit_usage", v) }
    /** JSON {"yyyy-MM-dd": {pkg: [millis in front, opens]}}, every app with an icon, last 14 days. */
    var appUsage: String?
        get() = sp.getString("app_usage", null)
        set(v) = sp.edit { putString("app_usage", v) }

    // Weekly summary (stats/WeekSummary.kt)
    var weekSummary: Boolean
        get() = sp.getBoolean("week_summary", true)
        set(v) = sp.edit { putBoolean("week_summary", v) }
    /** Minute of Sunday it comes. */
    var weekSummaryMinute: Int
        get() = sp.getInt("week_summary_min", 19 * 60)
        set(v) = sp.edit { putInt("week_summary_min", v) }

    // --- Piggy bank: euros put aside for every day won (stats/Rewards.kt) ---
    var piggyPerDay: Int
        get() = sp.getInt("piggy_per_day", 0)
        set(v) = sp.edit { putInt("piggy_per_day", v) }
    /** First day counted at the current rate. */
    var piggySince: String?
        get() = sp.getString("piggy_since", null)
        set(v) = sp.edit { putString("piggy_since", v) }
    /** Euros saved at earlier rates. */
    var piggyBanked: Int
        get() = sp.getInt("piggy_banked", 0)
        set(v) = sp.edit { putInt("piggy_banked", v) }
    var piggySpent: Int
        get() = sp.getInt("piggy_spent", 0)
        set(v) = sp.edit { putInt("piggy_spent", v) }

    // --- Surprises: small treats that turn up at random on days won ---
    var surprisesJson: String?
        get() = sp.getString("surprises", null)
        set(v) = sp.edit { putString("surprises", v) }
    /** One day won in this many brings a surprise (0 = off). */
    var surpriseOdds: Int
        get() = sp.getInt("surprise_odds", 3)
        set(v) = sp.edit { putInt("surprise_odds", v) }
    val surpriseSeed: Long
        get() = sp.getLong("surprise_seed", 0L).takeIf { it != 0L }
            ?: java.util.Random().nextLong().also { seed -> sp.edit { putLong("surprise_seed", seed) } }
    var surpriseShownDay: String?
        get() = sp.getString("surprise_shown", null)
        set(v) = sp.edit { putString("surprise_shown", v) }

    /** "Mañana me levanto para…", by day ("yyyy-MM-dd" → text), as JSON. */
    var wakePurposeJson: String?
        get() = sp.getString("wake_purpose", null)
        set(v) = sp.edit { putString("wake_purpose", v) }

    /** Warm colours, without blue, at night: the whole app, QRAlarm's own screens too. */
    var nightColors: Boolean
        get() = sp.getBoolean("night_colors", true)
        set(v) = sp.edit { putBoolean("night_colors", v) }
    var nightColorsFrom: Int
        get() = sp.getInt("night_colors_from", 21 * 60 + 30)
        set(v) = sp.edit { putInt("night_colors_from", v) }
    var nightColorsTo: Int
        get() = sp.getInt("night_colors_to", 7 * 60)
        set(v) = sp.edit { putInt("night_colors_to", v) }
    /** How much blue goes, 20–100 %: at 100 % none is left (everything amber); lower keeps more colours. */
    var nightColorsStrength: Int
        get() = sp.getInt("night_colors_strength", 60)
        set(v) = sp.edit { putInt("night_colors_strength", v) }

    /** Everything stored, for the backup. */
    internal fun snapshot(): Map<String, *> = sp.all

    /**
     * Replaces the stored settings with [values], except the keys [keepLocal] says belong to this
     * phone (clock anchors, what is running right now): those stay as they are.
     */
    internal fun replaceAll(values: Map<String, Any?>, keepLocal: (String) -> Boolean) {
        sp.edit(commit = true) {
            sp.all.keys.filterNot(keepLocal).forEach { remove(it) }
            values.filterKeys { !keepLocal(it) }.forEach { (k, v) ->
                @Suppress("UNCHECKED_CAST")
                when (v) {
                    is Boolean -> putBoolean(k, v)
                    is Int -> putInt(k, v)
                    is Long -> putLong(k, v)
                    is Float -> putFloat(k, v)
                    is String -> putString(k, v)
                    is Set<*> -> putStringSet(k, v as Set<String>)
                }
            }
        }
    }

    /**
     * True while anything that could switch Despertar off stays out of reach: the protection
     * window before and around the alarm, and the app-blocking hours and the minutes before them
     * (even if "protect the app" is off, or the block would be one tap away from being disabled).
     */
    /** Uninstalling, force-stopping or switching off the guard is stopped at any hour. */
    val protectAlways: Boolean get() = protectApp && protectHoursBefore < 0

    fun isLocked(now: Long = System.currentTimeMillis()): Boolean =
        isInProtectionWindow(now) || isInBlockWindow(now) || upcomingBlock(now) != null

    /** A wake-up check is waiting to fire or waiting for its tap (stale values are ignored). */
    fun isWakeCheckPending(now: Long = System.currentTimeMillis()): Boolean {
        val due = wakeCheckDueAt
        val deadline = wakeCheckDeadline
        return (due > 0 && now < due + 10 * 60_000L) || (deadline > 0 && now < deadline + 10 * 60_000L)
    }

    private companion object {
        // Decoded once per change: the guard asks on every window change.
        @Volatile private var cachedRaw: String? = null
        @Volatile private var cachedSchedules: List<BlockSchedule> = emptyList()
    }
}
