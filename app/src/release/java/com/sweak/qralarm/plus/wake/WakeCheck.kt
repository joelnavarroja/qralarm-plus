package com.sweak.qralarm.plus.wake

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.stats.WakeLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Wake-up check: some minutes after the alarm is dismissed, the phone asks "still awake?".
 * Without a tap in [RESPONSE_SECONDS] seconds, the alarm rings again and the code has to be
 * scanned again. Tapping a routine button shortly before counts as being awake.
 */
object WakeCheck {

    const val ACTION_DUE = "com.sweak.qralarm.plus.WAKE_CHECK_DUE"
    const val ACTION_CONFIRM = "com.sweak.qralarm.plus.WAKE_CHECK_CONFIRM"
    const val ACTION_TIMEOUT = "com.sweak.qralarm.plus.WAKE_CHECK_TIMEOUT"
    const val RESPONSE_SECONDS = 90

    private const val CHANNEL_ID = "despertar_wake_check"
    private const val NOTIFICATION_ID = 7_800
    private const val RC_DUE = 7_801
    private const val RC_TIMEOUT = 7_802
    private const val RC_CONFIRM = 7_803
    private const val RC_OPEN = 7_804
    /** A routine tap counts as awake if it came at most this long before the check... */
    private const val RECENT_ACTION_MS = 3 * 60_000L
    /** ...and in the second half of the wait, so one tap right after scanning is not enough. */
    private const val STALE_MS = 2 * 3_600_000L
    /** A running timer step (e.g. the shower) moves the check to its end, at most this far. */
    private const val MAX_POSTPONE_MS = 20 * 60_000L

    private val _version = MutableStateFlow(0L)
    /** Changes whenever a check starts or ends, so the check screen can react. */
    val version: StateFlow<Long> = _version.asStateFlow()

    private fun bump() {
        _version.value = System.nanoTime()
    }

    /** Called when an alarm is dismissed (not snoozed). */
    fun schedule(context: Context, alarmId: Long) {
        val prefs = PlusPrefs(context)
        prefs.trialCheck = WakeTrial.active(prefs)
        val minutes = if (prefs.trialCheck) WakeTrial.MINUTES else prefs.wakeCheckMinutes
        if (minutes <= 0) return
        val dueAt = System.currentTimeMillis() + minutes * 60_000L
        prefs.wakeCheckAlarmId = alarmId
        prefs.wakeCheckDeadline = 0
        prefs.wakeCheckDueAt = dueAt
        setAlarm(context, RC_DUE, ACTION_DUE, dueAt)
        bump()
    }

    /** Drops any pending check without counting it, e.g. because an alarm rings again. */
    fun cancel(context: Context) {
        val prefs = PlusPrefs(context)
        val wasPrompting = prefs.wakeCheckDeadline > 0
        prefs.wakeCheckDueAt = 0
        prefs.wakeCheckDeadline = 0
        cancelAlarm(context, RC_DUE, ACTION_DUE)
        cancelAlarm(context, RC_TIMEOUT, ACTION_TIMEOUT)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        if (wasPrompting) stopVibration(context)
        bump()
    }

    fun onDue(context: Context) {
        val prefs = PlusPrefs(context)
        val dueAt = prefs.wakeCheckDueAt
        if (dueAt == 0L) return
        val now = System.currentTimeMillis()
        if (Upstream.isAlarmRinging(context)) {
            prefs.wakeCheckDueAt = 0
            return
        }

        // In the middle of a timed routine step (shower...) nobody can tap: ask when it ends.
        val stepEndsAt = prefs.routineStepEndsAt
        if (prefs.routineActive && stepEndsAt > now && stepEndsAt - dueAt < MAX_POSTPONE_MS) {
            val newDue = stepEndsAt + 60_000L
            prefs.wakeCheckDueAt = newDue
            setAlarm(context, RC_DUE, ACTION_DUE, newDue)
            return
        }
        prefs.wakeCheckDueAt = 0

        val wait = (if (prefs.trialCheck) WakeTrial.MINUTES else prefs.wakeCheckMinutes) * 60_000L
        val tapWindow = minOf(RECENT_ACTION_MS, wait / 2)
        if (prefs.lastUserActionAt > 0 && now - prefs.lastUserActionAt < tapWindow) {
            WakeLog.onWakeCheck(prefs, passed = true)
            bump()
            return
        }

        if (prefs.trialCheck) WakeLog.trialEvent(prefs)
        val deadline = now + RESPONSE_SECONDS * 1_000L
        prefs.wakeCheckDeadline = deadline
        setAlarm(context, RC_TIMEOUT, ACTION_TIMEOUT, deadline)
        vibrate(context)
        showNotification(context, deadline)
        openScreen(context)
        bump()
    }

    fun confirm(context: Context, method: String = "local") {
        val prefs = PlusPrefs(context)
        if (prefs.wakeCheckDeadline == 0L) return
        if (prefs.trialCheck) WakeLog.trialEvent(prefs, method)
        prefs.wakeCheckDeadline = 0
        cancelAlarm(context, RC_TIMEOUT, ACTION_TIMEOUT)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        stopVibration(context)
        WakeLog.onWakeCheck(prefs, passed = true)
        bump()
    }

    fun onTimeout(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.wakeCheckDeadline == 0L) return
        prefs.wakeCheckDeadline = 0
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        stopVibration(context)
        WakeLog.onWakeCheck(prefs, passed = false)
        val alarmId = prefs.wakeCheckAlarmId
        if (alarmId >= 0 && !Upstream.isAlarmRinging(context)) {
            Upstream.scheduleImmediateRing(context, alarmId)
        }
        bump()
    }

    /**
     * After a reboot: a check that was running counts as failed; a scheduled one is set again.
     * Checks from hours ago (the battery died, say) are dropped instead.
     */
    fun restoreAfterBoot(context: Context) {
        val prefs = PlusPrefs(context)
        val now = System.currentTimeMillis()
        val deadline = prefs.wakeCheckDeadline
        val dueAt = prefs.wakeCheckDueAt
        if ((deadline > 0 && now - deadline > STALE_MS) || (dueAt > 0 && now - dueAt > STALE_MS)) {
            prefs.wakeCheckDeadline = 0
            prefs.wakeCheckDueAt = 0
            return
        }
        when {
            prefs.wakeCheckDeadline > 0 -> {
                prefs.wakeCheckDeadline = 1 // make onTimeout act even if the deadline is stale
                onTimeout(context)
            }
            prefs.wakeCheckDueAt > 0 -> setAlarm(
                context, RC_DUE, ACTION_DUE, maxOf(prefs.wakeCheckDueAt, now + 5_000L)
            )
        }
    }

    fun secondsLeft(context: Context): Int {
        val deadline = PlusPrefs(context).wakeCheckDeadline
        if (deadline == 0L) return 0
        return ((deadline - System.currentTimeMillis()) / 1_000L).toInt().coerceAtLeast(0)
    }

    // --- Alarms, notification, screen, vibration -------------------------------------------

    private fun receiverIntent(context: Context, requestCode: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, WakeCheckReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun setAlarm(context: Context, requestCode: Int, action: String, at: Long) {
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            at,
            receiverIntent(context, requestCode, action)
        )
    }

    private fun cancelAlarm(context: Context, requestCode: Int, action: String) {
        context.getSystemService(AlarmManager::class.java).cancel(receiverIntent(context, requestCode, action))
    }

    private fun screenIntent(context: Context) =
        Intent(context, WakeCheckActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        )

    private fun openScreen(context: Context) {
        try {
            context.startActivity(screenIntent(context))
        } catch (_: Throwable) {
            /* the full-screen notification is still there */
        }
    }

    internal fun ensureChannel(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Comprobación de despertar", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                )
                enableVibration(true)
                setBypassDnd(true)
            }
        )
    }

    private fun showNotification(context: Context, deadline: Long) {
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            RC_OPEN,
            screenIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle("¿Sigues despierto?")
            .setContentText("Pulsa «Estoy despierto» o la alarma volverá a sonar.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(deadline)
            .setShowWhen(true)
            .setTimeoutAfter(RESPONSE_SECONDS * 1_000L + 5_000L)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, "Estoy despierto", receiverIntent(context, RC_CONFIRM, ACTION_CONFIRM))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    /**
     * Always from the application: Android only cancels a vibration for the same context that
     * started it, and this one starts in a receiver and is stopped from the screen.
     */
    private fun vibrator(context: Context): Vibrator? = context.applicationContext.let { app ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Vibrator::class.java)
        }
    }

    private fun vibrate(context: Context) {
        // Pulses for the whole response time, so a dozing user notices it.
        val pattern = longArrayOf(0, 600, 900)
        val repeats = (RESPONSE_SECONDS * 1_000L / pattern.sum()).toInt()
        val timings = LongArray(1 + repeats * 2) { i -> if (i == 0) 0 else pattern[1 + (i - 1) % 2] }
        val effect = VibrationEffect.createWaveform(timings, -1)
        // Alarm usage, or Android drops vibrations from apps that are not on screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator(context)?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator(context)?.vibrate(
                effect,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        }
    }

    private fun stopVibration(context: Context) {
        vibrator(context)?.cancel()
    }
}

class WakeCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WakeCheck.ACTION_DUE -> WakeCheck.onDue(context)
            WakeCheck.ACTION_CONFIRM -> WakeCheck.confirm(context)
            WakeCheck.ACTION_TIMEOUT -> WakeCheck.onTimeout(context)
        }
    }
}
