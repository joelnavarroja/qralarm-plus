package com.sweak.qralarm.plus.routine

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.stats.WakeLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Runs a routine (morning or night) one step at a time. Its state lives in [PlusPrefs], so the
 * routine survives the process being restarted; step timers and scan deadlines are exact alarms.
 * In the morning, a code not scanned in time makes the alarm ring again; once it is dismissed,
 * the routine carries on from the same step.
 */
object RoutineEngine {

    const val ACTION_STEP_END = "com.sweak.qralarm.plus.ROUTINE_STEP_END"
    const val ACTION_NEXT = "com.sweak.qralarm.plus.ROUTINE_NEXT"
    const val ACTION_STOP = "com.sweak.qralarm.plus.ROUTINE_STOP"
    const val EXTRA_STEP = "step"

    private const val CHANNEL_ID = "despertar_routine"
    private const val NOTIFICATION_ID = 7_700
    private const val STEP_END_REQUEST_CODE = 7_701

    private val handler = Handler(Looper.getMainLooper())

    private val _version = MutableStateFlow(0L)
    /** Changes whenever the routine moves on, so the routine screen can redraw. */
    val version: StateFlow<Long> = _version.asStateFlow()

    data class Snapshot(
        val active: Boolean,
        val kind: RoutineKind,
        val index: Int,
        val total: Int,
        val step: RoutineStep?,
        val endsAt: Long,
        val canStop: Boolean
    )

    private const val RESUME_WINDOW_MS = 3 * 3_600_000L

    private fun kind(prefs: PlusPrefs) = RoutineKind.of(prefs.routineKind)

    fun snapshot(context: Context): Snapshot {
        val prefs = PlusPrefs(context)
        val kind = kind(prefs)
        val steps = RoutineStore.load(prefs, kind)
        val index = prefs.routineStepIndex
        return Snapshot(
            active = prefs.routineActive,
            kind = kind,
            index = index,
            total = steps.size,
            step = steps.getOrNull(index),
            endsAt = prefs.routineStepEndsAt,
            canStop = !prefs.routineLocked
        )
    }

    fun start(context: Context, kind: RoutineKind = RoutineKind.MORNING, alarmId: Long = -1) {
        val prefs = PlusPrefs(context)
        if (RoutineStore.load(prefs, kind).isEmpty()) return
        prefs.routineKind = kind.key
        prefs.routineStartedAt = System.currentTimeMillis()
        prefs.routineAlarmId = alarmId
        prefs.routineActive = true
        goTo(context, 0, previous = null)
    }

    /** After the alarm is dismissed: carry on with a morning routine the alarm interrupted, or start it. */
    fun resumeOrStart(context: Context, alarmId: Long?) {
        val prefs = PlusPrefs(context)
        val interrupted = prefs.routineActive && kind(prefs) == RoutineKind.MORNING &&
            System.currentTimeMillis() - prefs.routineStartedAt < RESUME_WINDOW_MS
        if (interrupted) {
            if (alarmId != null) prefs.routineAlarmId = alarmId
            goTo(context, prefs.routineStepIndex, previous = null)
        } else {
            start(context, RoutineKind.MORNING, alarmId ?: -1)
        }
    }

    /** The alarm rings: a morning routine waits (it resumes after the dismissal); a night one ends. */
    fun pauseForAlarm(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val steps = RoutineStore.load(prefs, kind(prefs))
        val current = steps.getOrNull(prefs.routineStepIndex)
        if (kind(prefs) != RoutineKind.MORNING ||
            System.currentTimeMillis() - prefs.routineStartedAt > RESUME_WINDOW_MS
        ) {
            finish(context, current, completed = false)
            return
        }
        handler.removeCallbacksAndMessages(null)
        if (current?.mediaLink?.isNotBlank() == true) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        cancelStepEnd(context)
        prefs.routineStepEndsAt = 0
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        _version.value = System.nanoTime()
    }

    /**
     * Moves on to the next step. [byUser] is false when a step timer ran out; a tap by the user
     * also proves they are awake. A step with a code only moves on when [scanned].
     */
    fun next(context: Context, byUser: Boolean = true, scanned: Boolean = false) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val steps = RoutineStore.load(prefs, kind(prefs))
        val index = prefs.routineStepIndex
        val current = steps.getOrNull(index)
        if (current?.isScan == true && !scanned) {
            openScreen(context)
            return
        }
        if (byUser) prefs.lastUserActionAt = System.currentTimeMillis()
        goTo(context, index + 1, previous = current)
    }

    /** A step timer or scan deadline ran out. */
    fun onStepEnd(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val current = RoutineStore.load(prefs, kind(prefs)).getOrNull(prefs.routineStepIndex)
        if (current?.isScan != true) {
            next(context, byUser = false)
            return
        }
        // Code not scanned in time: the alarm rings again; the routine resumes on dismissal.
        val alarmId = prefs.routineAlarmId
        if (kind(prefs) == RoutineKind.MORNING && alarmId >= 0 && !Upstream.isAlarmRinging(context)) {
            WakeLog.onWakeCheck(prefs, passed = false)
            Upstream.scheduleImmediateRing(context, alarmId)
        }
    }

    /** Returns false when the routine cannot be stopped now (a required code is still to scan). */
    fun stop(context: Context): Boolean {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return true
        if (prefs.routineLocked) return false
        val current = RoutineStore.load(prefs, kind(prefs)).getOrNull(prefs.routineStepIndex)
        finish(context, previous = current, completed = false)
        return true
    }

    private fun goTo(context: Context, index: Int, previous: RoutineStep?) {
        val prefs = PlusPrefs(context)
        val kind = kind(prefs)
        val steps = RoutineStore.load(prefs, kind)
        handler.removeCallbacksAndMessages(null)

        if (index >= steps.size) {
            finish(context, previous, completed = true)
            return
        }
        if (previous?.mediaLink?.isNotBlank() == true) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)

        val step = steps[index]
        val hasDeadline = step.isScan && kind == RoutineKind.MORNING && step.minutes > 0
        val endsAt = if ((step.mode == StepMode.TIMER || hasDeadline) && step.minutes > 0) {
            System.currentTimeMillis() + step.minutes * 60_000L
        } else 0L

        prefs.routineStepIndex = index
        prefs.routineStepEndsAt = endsAt
        prefs.routineLocked = kind == RoutineKind.MORNING &&
            steps.drop(index).any { it.isScan && it.minutes > 0 }
        if (endsAt > 0) scheduleStepEnd(context, index, endsAt) else cancelStepEnd(context)

        vibrate(context)
        showNotification(context, step, index, steps.size, endsAt, canStop = !prefs.routineLocked)
        openScreen(context)
        if (step.mediaLink.isNotBlank()) startMedia(context, step)
        _version.value = System.nanoTime()
    }

    private fun finish(context: Context, previous: RoutineStep?, completed: Boolean) {
        val prefs = PlusPrefs(context)
        val kind = kind(prefs)
        handler.removeCallbacksAndMessages(null)
        if (previous?.mediaLink?.isNotBlank() == true) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        cancelStepEnd(context)
        prefs.routineActive = false
        prefs.routineLocked = false
        prefs.routineStepEndsAt = 0
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.cancel(NOTIFICATION_ID)
        if (completed) {
            if (kind == RoutineKind.MORNING) WakeLog.onRoutineDone(prefs)
            vibrate(context)
            ensureChannel(context)
            notificationManager.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_qralarm)
                    .setContentTitle(
                        if (kind == RoutineKind.NIGHT) "Buenas noches"
                        else context.getString(R.string.plus_routine_done_title)
                    )
                    .setContentText(
                        if (kind == RoutineKind.NIGHT) "Rutina de noche completada."
                        else context.getString(R.string.plus_routine_done_text)
                    )
                    .setAutoCancel(true)
                    .setTimeoutAfter(15 * 60_000L)
                    .build()
            )
        }
        _version.value = System.nanoTime()
    }

    // --- Music -----------------------------------------------------------------------------

    private fun startMedia(context: Context, step: RoutineStep) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val volume = (max * step.volumePercent / 100).coerceIn(1, max)
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        } catch (_: SecurityException) {
            /* no-op */
        }

        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(step.mediaLink.trim()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: ActivityNotFoundException) {
            return
        } catch (_: SecurityException) {
            return
        }

        // Pressing the play button on the page that opened plays exactly that playlist;
        // the media play key is the fallback, and resumes whatever was playing last.
        handler.postDelayed({ GuardService.instance?.clickPlayButton() }, 3_500)
        handler.postDelayed({
            if (!audioManager.isMusicActive) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY)
        }, 5_500)
        handler.postDelayed({ openScreen(context) }, 9_000)
    }

    private fun sendMediaKey(context: Context, keyCode: Int) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    // --- Screen, notification, vibration, timers -------------------------------------------

    private fun openScreen(context: Context) {
        try {
            context.startActivity(
                Intent(context, RoutineActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            )
        } catch (_: Throwable) {
            /* the notification is still there */
        }
    }

    private fun ensureChannel(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.plus_routine_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    private fun showNotification(
        context: Context,
        step: RoutineStep,
        index: Int,
        total: Int,
        endsAt: Long,
        canStop: Boolean
    ) {
        ensureChannel(context)
        val isLast = index == total - 1
        val text = step.instructions.ifBlank {
            when {
                step.isScan -> "Escanea el código para seguir."
                endsAt > 0 -> context.getString(R.string.plus_routine_timer_hint)
                else -> context.getString(R.string.plus_routine_manual_hint)
            }
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setContentTitle(
                context.getString(R.string.plus_routine_step_title, index + 1, total, step.title)
            )
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, RoutineActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        if (!step.isScan) {
            builder.addAction(
                0,
                context.getString(if (isLast) R.string.plus_routine_finish else R.string.plus_routine_done),
                receiverIntent(context, ACTION_NEXT, 1)
            )
        }
        if (canStop) {
            builder.addAction(0, context.getString(R.string.plus_routine_stop), receiverIntent(context, ACTION_STOP, 2))
        }

        if (endsAt > 0) {
            builder.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(endsAt)
                .setShowWhen(true)
        }
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    private fun receiverIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, RoutineReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun stepEndIntent(context: Context, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            STEP_END_REQUEST_CODE,
            Intent(context, RoutineReceiver::class.java)
                .setAction(ACTION_STEP_END)
                .putExtra(EXTRA_STEP, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleStepEnd(context: Context, index: Int, endsAt: Long) {
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            endsAt,
            stepEndIntent(context, index)
        )
    }

    private fun cancelStepEnd(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(stepEndIntent(context, 0))
    }

    private fun vibrate(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1)
        // Alarm usage, or Android drops vibrations from apps that are not on screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        when (intent.action) {
            RoutineEngine.ACTION_STEP_END -> {
                val step = intent.getIntExtra(RoutineEngine.EXTRA_STEP, -1)
                if (prefs.routineActive && prefs.routineStepIndex == step) RoutineEngine.onStepEnd(context)
            }
            RoutineEngine.ACTION_NEXT -> RoutineEngine.next(context)
            RoutineEngine.ACTION_STOP -> RoutineEngine.stop(context)
        }
    }
}
