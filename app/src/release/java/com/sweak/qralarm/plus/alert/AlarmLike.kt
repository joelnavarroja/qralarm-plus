package com.sweak.qralarm.plus.alert

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService

/**
 * Reminders that behave like an alarm: a full screen over whatever is open (or over the lock
 * screen), ringing and vibrating in a loop until it is answered.
 *
 * The app rings by itself (alarm volume, alarm vibration), not through the notification: so it
 * rings even if the screen cannot be opened, and the screen's lifecycle cannot cut it short.
 */
object AlarmLike {

    /** How long a reminder rings if nobody answers it. */
    private const val RING_MILLIS = 60_000L

    /** Posts the reminders quietly (the app rings itself) but as loud as Android allows: heads-up + full screen. */
    private const val CHANNEL_ID = "plus_alarm_like_v2"
    private const val OLD_CHANNEL_ID = "plus_alarm_like"

    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable {
        stopRinging()
        // The screen may go dark now; the reminder waits for the next unlock.
        current?.let { pending = it to System.currentTimeMillis() + PENDING_MILLIS }
        unanswered.toList().forEach { it() }
    }

    /** How long an unanswered reminder waits to be shown again on unlock. */
    private const val PENDING_MILLIS = 3 * 3_600_000L
    /** The screen of the reminder ringing now. */
    private var current: Intent? = null
    /** An unanswered reminder, to show (silently) the next time the phone is unlocked. */
    private var pending: Pair<Intent, Long>? = null

    /** The phone was unlocked: the unanswered reminder, if any, is there to answer. */
    fun reopenPending(context: Context) {
        val (screen, until) = pending ?: return
        pending = null
        if (System.currentTimeMillis() < until) runCatching { context.startActivity(screen) }
    }
    /** Screens showing a reminder: they close when it stops ringing unanswered (the screen must not stay on). */
    private val unanswered = mutableListOf<() -> Unit>()

    fun onUnanswered(listener: () -> Unit) {
        unanswered += listener
    }

    fun removeOnUnanswered(listener: () -> Unit) {
        unanswered -= listener
    }

    /** A reminder is ringing now. */
    fun isRinging(): Boolean = player != null || vibrator != null
    private var volume = 1f
    /** Volume rising step by step to full, when the reminder starts soft. */
    private val rise: Runnable = object : Runnable {
        override fun run() {
            volume = (volume + 0.06f).coerceAtMost(1f)
            player?.setVolume(volume, volume)
            if (volume < 1f) handler.postDelayed(this, 1_000L)
        }
    }
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    /**
     * Shows [builder] (made on its own channel, whose sound settings choose the ringing) as a
     * full-screen reminder for [screen], rings, and opens [screen] directly when the protection
     * service is on (Android then lets the app open a screen over others).
     */
    fun show(
        context: Context, id: Int, builder: NotificationCompat.Builder, screen: Intent, requestCode: Int,
        attempt: Int = 0, canRepeat: Boolean = true,
        /** False for what you have just asked for (a test, your own pomodoro): it rings even after the night routine. */
        quietAtNight: Boolean = true
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (quietAtNight && com.sweak.qralarm.plus.routine.NightRoutine.resting(PlusPrefs(context))) {
            // The night routine is done: it is there to read, but it does not wake anybody up.
            builder.setSilent(true)
                .setContentIntent(PendingIntent.getActivity(context, requestCode, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            try {
                manager.notify(id, builder.build())
            } catch (_: SecurityException) {
                /* notifications not allowed */
            }
            return
        }
        val built = builder.build()
        val soundChannel = built.channelId
        val title = built.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = built.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Avisos como alarma", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "La pantalla de cada aviso. Suena aparte, con el sonido de su propio canal."
                setSound(null, null)
                // Also vibrates through the notification: a second way in, in case the phone mutes
                // the app's own alarm vibration.
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 700, 400, 700, 400, 700, 400, 700)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        manager.deleteNotificationChannel(OLD_CHANNEL_ID)
        com.sweak.qralarm.plus.PlusNotify.dress(context, builder, text)
        val open = PendingIntent.getActivity(context, requestCode, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        builder
            .setChannelId(CHANNEL_ID)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(
                0, "Silenciar",
                PendingIntent.getBroadcast(
                    context, requestCode, Intent(context, QuietReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(0, "Abrir", open)
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context, requestCode, Intent(context, SilenceReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        try {
            manager.notify(id, builder.build())
        } catch (_: SecurityException) {
            /* notifications not allowed: the screen and the ringing still come */
        }
        current = screen
        pending = null
        ring(context.applicationContext, soundChannel)
        if (canRepeat) scheduleRepeat(context, Repeat(id, screen, title, text, soundChannel, requestCode, attempt + 1))
        if (GuardService.isRunning()) runCatching { context.startActivity(screen) }
    }

    /** One more ring of an unanswered reminder: what it takes to show it again. */
    private class Repeat(
        val id: Int,
        val screen: Intent,
        val title: String,
        val text: String,
        val channel: String?,
        val requestCode: Int,
        val attempt: Int
    )

    private const val REPEAT_REQUEST_CODE = 7_990
    private const val EXTRA_ID = "id"
    private const val EXTRA_SCREEN = "screen"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_TEXT = "text"
    private const val EXTRA_CHANNEL = "channel"
    private const val EXTRA_REQUEST_CODE = "request_code"
    private const val EXTRA_ATTEMPT = "attempt"

    private fun repeatIntent(context: Context, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REPEAT_REQUEST_CODE,
            Intent(context, RepeatReceiver::class.java).apply(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /**
     * Unless answered first, the reminder comes back a few minutes after it stops ringing (set now:
     * it must come back even if the app is closed meanwhile).
     */
    private fun scheduleRepeat(context: Context, repeat: Repeat) {
        val prefs = PlusPrefs(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(repeatIntent(context))
        if (repeat.attempt > prefs.reminderRepeats) return
        val at = System.currentTimeMillis() + RING_MILLIS + prefs.reminderRepeatMinutes * 60_000L
        val intent = repeatIntent(context) {
            putExtra(EXTRA_ID, repeat.id)
            putExtra(EXTRA_SCREEN, repeat.screen)
            putExtra(EXTRA_TITLE, repeat.title)
            putExtra(EXTRA_TEXT, repeat.text)
            putExtra(EXTRA_CHANNEL, repeat.channel)
            putExtra(EXTRA_REQUEST_CODE, repeat.requestCode)
            putExtra(EXTRA_ATTEMPT, repeat.attempt)
        }
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    /** The unanswered reminder, again. */
    internal fun repeat(context: Context, intent: Intent) {
        @Suppress("DEPRECATION")
        val screen = intent.getParcelableExtra<Intent>(EXTRA_SCREEN) ?: return
        val channel = intent.getStringExtra(EXTRA_CHANNEL) ?: return
        val attempt = intent.getIntExtra(EXTRA_ATTEMPT, 1)
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(intent.getStringExtra(EXTRA_TITLE).orEmpty())
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText("Sin responder · aviso ${attempt + 1}")
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 3_600_000L)
        show(context, intent.getIntExtra(EXTRA_ID, 0), builder, screen, intent.getIntExtra(EXTRA_REQUEST_CODE, 0), attempt)
    }

    /** "Silenciar" on the notification: quiet now, the reminder stays (and shows again on unlock). */
    fun quiet() {
        if (isRinging()) timeout.run()
    }

    /** The reminder was answered (or swiped away): stops ringing, and it will not come back. */
    fun silence(context: Context) {
        stopRinging()
        current = null
        pending = null
        context.getSystemService(AlarmManager::class.java).cancel(repeatIntent(context))
    }

    /** Stops the ringing only: unanswered, the reminder still comes back later. */
    private fun stopRinging() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(rise)
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    /** Rings with the sound chosen for [channelId] (or the alarm sound), as an alarm does. */
    private fun ring(context: Context, channelId: String?) {
        stopRinging()
        val channel = channelId?.let { context.getSystemService(NotificationManager::class.java).getNotificationChannel(it) }
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return // that kind of reminder is turned off
        val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        player = listOfNotNull(channel?.sound, alarm, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .distinct()
            .firstNotNullOfOrNull { play(context, it) }
        // Soft at first (a meeting, the metro), full volume within ~15 s if nobody answers.
        volume = if (PlusPrefs(context).reminderCrescendo) 0.12f else 1f
        player?.setVolume(volume, volume)
        if (volume < 1f) handler.postDelayed(rise, 1_000L)
        vibrator = vibrate(context)
        handler.postDelayed(timeout, RING_MILLIS)
    }

    private fun play(context: Context, uri: Uri): MediaPlayer? = runCatching {
        MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            try {
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            } catch (t: Throwable) {
                release()
                throw t
            }
        }
    }.getOrNull()

    /** Vibrates as an alarm: Android mutes other vibrations in silent mode or from the background. */
    @Suppress("DEPRECATION")
    private fun vibrate(context: Context): Vibrator? = runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
        if (!vibrator.hasVibrator()) return@runCatching null
        val timings = longArrayOf(0, 700, 400, 700, 1_000)
        val effect = if (vibrator.hasAmplitudeControl()) VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255, 0), 0)
        else VibrationEffect.createWaveform(timings, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
        vibrator
    }.getOrNull()
}

/** The reminder was swiped away: stop ringing. */
class SilenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AlarmLike.silence(context)
}

/** An unanswered reminder's time to ring again. */
class RepeatReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AlarmLike.repeat(context, intent)
}

/** "Silenciar" on a reminder's notification. */
class QuietReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AlarmLike.quiet()
}
