package com.sweak.qralarm.plus.alert

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.plus.guard.GuardService

/**
 * Reminders that behave like an alarm: a full screen over whatever is open (or over the lock
 * screen), ringing in a loop until it is answered.
 */
object AlarmLike {

    /** How long a reminder rings if nobody answers it. */
    private const val RING_MILLIS = 60_000L

    /**
     * Posts [builder] as a full-screen notification for [screen] and, when the protection service
     * is on (Android then lets the app open a screen over others), opens [screen] directly: with the
     * phone in use Android would otherwise show it as a small notification only.
     */
    fun show(context: Context, id: Int, builder: NotificationCompat.Builder, screen: Intent, requestCode: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val direct = GuardService.isRunning()
        builder
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(
                PendingIntent.getActivity(context, requestCode, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                true
            )
        // The screen rings by itself: the notification stays quiet in the shade instead of covering it.
        if (direct) builder.setSilent(true)
        post(manager, id, builder.build())
        if (direct) {
            try {
                context.startActivity(screen)
            } catch (_: Throwable) {
                post(manager, id, builder.setSilent(false).build()) // not allowed after all: it sounds itself
            }
        }
    }

    private fun post(manager: NotificationManager, id: Int, notification: Notification) {
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            /* notifications not allowed */
        }
    }

    /** The ringing of one reminder screen; [stop] it when answered or left. */
    class Ringer(private val context: Context) {
        private var player: MediaPlayer? = null
        private val handler = Handler(Looper.getMainLooper())
        private val timeout = Runnable { stop() }

        /** Rings with the sound chosen for [channelId] (or the alarm sound), as an alarm does. */
        fun start(channelId: String?) {
            stop()
            val channel = channelId?.let { context.getSystemService(NotificationManager::class.java).getNotificationChannel(it) }
            if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return
            val uri: Uri? = when {
                channel != null -> channel.sound ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                else -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            if (uri != null) {
                player = runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        setDataSource(context, uri)
                        isLooping = true
                        prepare()
                        start()
                    }
                }.getOrNull()
            }
            if (channel?.shouldVibrate() != false) {
                runCatching {
                    context.getSystemService(Vibrator::class.java)
                        ?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 400, 500, 1_200), 0))
                }
            }
            handler.postDelayed(timeout, RING_MILLIS)
        }

        fun stop() {
            handler.removeCallbacks(timeout)
            player?.let { runCatching { it.stop() }; it.release() }
            player = null
            runCatching { context.getSystemService(Vibrator::class.java)?.cancel() }
        }
    }
}
