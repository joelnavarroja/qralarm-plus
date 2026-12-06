package com.sweak.qralarm.plus.routine

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.stats.WakeLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Runs the morning routine one step at a time. Its state lives in [PlusPrefs], so the routine
 * survives the process being restarted; step timers are exact alarms.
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
        val index: Int,
        val total: Int,
        val step: RoutineStep?,
        val endsAt: Long
    )

    fun snapshot(context: Context): Snapshot {
        val prefs = PlusPrefs(context)
        val steps = RoutineStore.load(prefs)
        val index = prefs.routineStepIndex
        return Snapshot(
            active = prefs.routineActive,
            index = index,
            total = steps.size,
            step = steps.getOrNull(index),
            endsAt = prefs.routineStepEndsAt
        )
    }

    fun start(context: Context) {
        val prefs = PlusPrefs(context)
        if (RoutineStore.load(prefs).isEmpty()) return
        prefs.routineActive = true
        goTo(context, 0, previous = null)
    }

    /** [byUser] is false when a step timer ran out; a tap by the user also proves they are awake. */
    fun next(context: Context, byUser: Boolean = true) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        if (byUser) prefs.lastUserActionAt = System.currentTimeMillis()
        val steps = RoutineStore.load(prefs)
        val index = prefs.routineStepIndex
        goTo(context, index + 1, previous = steps.getOrNull(index))
    }

    fun stop(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val current = RoutineStore.load(prefs).getOrNull(prefs.routineStepIndex)
        finish(context, previous = current, completed = false)
    }

    private fun goTo(context: Context, index: Int, previous: RoutineStep?) {
        val prefs = PlusPrefs(context)
        val steps = RoutineStore.load(prefs)
        handler.removeCallbacksAndMessages(null)

        if (index >= steps.size) {
            finish(context, previous, completed = true)
            return
        }
        if (previous?.mediaLink?.isNotBlank() == true) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)

        val step = steps[index]
        val endsAt = if (step.mode == StepMode.TIMER && step.minutes > 0) {
            System.currentTimeMillis() + step.minutes * 60_000L
        } else 0L

        prefs.routineStepIndex = index
        prefs.routineStepEndsAt = endsAt
        if (endsAt > 0) scheduleStepEnd(context, index, endsAt) else cancelStepEnd(context)

        vibrate(context)
        showNotification(context, step, index, steps.size, endsAt)
        openScreen(context)
        if (step.mediaLink.isNotBlank()) startMedia(context, step)
        _version.value = System.nanoTime()
    }

    private fun finish(context: Context, previous: RoutineStep?, completed: Boolean) {
        val prefs = PlusPrefs(context)
        handler.removeCallbacksAndMessages(null)
        if (previous?.mediaLink?.isNotBlank() == true) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        cancelStepEnd(context)
        prefs.routineActive = false
        prefs.routineStepEndsAt = 0
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.cancel(NOTIFICATION_ID)
        if (completed) {
            WakeLog.onRoutineDone(prefs)
            vibrate(context)
            ensureChannel(context)
            notificationManager.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_qralarm)
                    .setContentTitle(context.getString(R.string.plus_routine_done_title))
                    .setContentText(context.getString(R.string.plus_routine_done_text))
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
        endsAt: Long
    ) {
        ensureChannel(context)
        val isLast = index == total - 1
        val text = step.instructions.ifBlank {
            context.getString(
                if (endsAt > 0) R.string.plus_routine_timer_hint else R.string.plus_routine_manual_hint
            )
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
            .addAction(
                0,
                context.getString(if (isLast) R.string.plus_routine_finish else R.string.plus_routine_done),
                receiverIntent(context, ACTION_NEXT, 1)
            )
            .addAction(0, context.getString(R.string.plus_routine_stop), receiverIntent(context, ACTION_STOP, 2))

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
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        when (intent.action) {
            RoutineEngine.ACTION_STEP_END -> {
                val step = intent.getIntExtra(RoutineEngine.EXTRA_STEP, -1)
                if (prefs.routineActive && prefs.routineStepIndex == step) {
                    RoutineEngine.next(context, byUser = false)
                }
            }
            RoutineEngine.ACTION_NEXT -> RoutineEngine.next(context)
            RoutineEngine.ACTION_STOP -> RoutineEngine.stop(context)
        }
    }
}
