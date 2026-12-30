package com.sweak.qralarm.plus.routine

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.sleep.Bedtime
import java.util.Calendar

/**
 * Starts the night routine every evening: at a fixed time, or together with the bedtime
 * heads-up.
 */
object NightRoutine {

    const val ACTION_START = "com.sweak.qralarm.plus.NIGHT_ROUTINE"
    private const val REQUEST_CODE = 7_950

    /** When the night routine should start next, or 0 for never. */
    fun nextStart(prefs: PlusPrefs, nextAlarmAt: Long, now: Long = System.currentTimeMillis()): Long {
        if (!prefs.nightRoutineEnabled) return 0
        val minute = prefs.nightStartMinute
        if (minute < 0) {
            // With the bedtime heads-up: the first bedtime whose heads-up is still ahead.
            val lead = prefs.bedtimeLeadMinutes * 60_000L
            val bedtime = Bedtime.nextBedtime(prefs, nextAlarmAt, now + lead)
            val start = bedtime - lead
            return if (bedtime > 0 && start > now) start else 0
        }
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minute / 60)
            set(Calendar.MINUTE, minute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= now) calendar.add(Calendar.DAY_OF_YEAR, 1)
        return calendar.timeInMillis
    }

    fun reschedule(context: Context, nextAlarmAt: Long) {
        val prefs = PlusPrefs(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(intent(context))
        val at = nextStart(prefs, nextAlarmAt)
        prefs.nightScheduledAt = at
        if (at > 0) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context))
    }

    private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, NightRoutineReceiver::class.java).setAction(ACTION_START),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Already done tonight (started early): the evening it counts for, as in Wins. */
    fun doneTonight(prefs: PlusPrefs): Boolean =
        com.sweak.qralarm.plus.stats.FocusLog.dayKey(System.currentTimeMillis() + prefs.clockOffset - 6 * 3_600_000L) in prefs.nightDoneDays

    /**
     * The night routine is done and no alarm has rung since: you may be asleep already, also when
     * you did it early. Until then reminders wait in the notifications, without a sound.
     */
    fun resting(prefs: PlusPrefs): Boolean = doneTonight(prefs) && prefs.nightDoneAt > 0 &&
        (com.sweak.qralarm.plus.stats.WakeLog.load(prefs).lastOrNull()?.ringAt ?: 0L) < prefs.nightDoneAt

    internal fun onStart(context: Context) {
        val prefs = PlusPrefs(context)
        // A morning routine left open all day (a manual step never tapped) gives way to the night one.
        val free = !prefs.routineActive || RoutineEngine.isStale(prefs)
        if (prefs.nightRoutineEnabled && free && !doneTonight(prefs) && !Upstream.isAlarmRinging(context)) {
            RoutineEngine.start(context, RoutineKind.NIGHT, alert = true)
        }
        // A fixed time (or fixed bedtime) repeats tomorrow; one counted from the alarm waits for the next alarm.
        prefs.nightScheduledAt = 0
        reschedule(context, prefs.nextAlarmMillis)
    }
}

class NightRoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == NightRoutine.ACTION_START) NightRoutine.onStart(context)
    }
}
