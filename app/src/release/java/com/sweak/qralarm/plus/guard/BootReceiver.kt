package com.sweak.qralarm.plus.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.update.UpdateScheduler
import com.sweak.qralarm.plus.wake.WakeCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * After a reboot: if an alarm was still ringing when the phone went off (upstream keeps it marked
 * as running), it rings again until the code is scanned. Switching the phone off is no escape.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = PlusPrefs(context)
                if (prefs.resumeAfterReboot) {
                    val interrupted = try {
                        Upstream.interruptedAlarm(context)
                    } catch (_: Throwable) {
                        null // storage not unlocked yet; BOOT_COMPLETED will try again
                    }
                    // Only if this app saw it ringing lately: an alarm left marked as running by
                    // mistake must not start ringing after an update or a reboot.
                    val since = prefs.ringingSince
                    val sawIt = since > 0 && System.currentTimeMillis() - since in 0 until 3 * 3_600_000L
                    if (interrupted != null && sawIt && !Upstream.isAlarmRinging(context)) {
                        Upstream.scheduleImmediateRing(context, interrupted.alarmId)
                    }
                }
                if (intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
                    // Switching the phone off during a wake-up check counts as failing it:
                    if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) WakeCheck.restoreAfterBoot(context)
                    // ...and so does missing a routine scan deadline while it was off.
                    RoutineEngine.restore(context)
                    UpdateScheduler.ensureScheduled(context)
                    // Alarms are gone after a reboot or an update: the pomodoro and the goal reminders.
                    Pomodoro.restore(context)
                    DayPlans.reschedule(context)
                    runCatching { GuardWatch.schedule(context, prefs, Upstream.nextAlarmTimeMillis(context)) }
                    com.sweak.qralarm.plus.stats.WeekSummary.schedule(context)
                    com.sweak.qralarm.plus.stats.Rewards.schedule(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
