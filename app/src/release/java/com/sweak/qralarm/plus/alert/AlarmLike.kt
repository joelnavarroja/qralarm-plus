package com.sweak.qralarm.plus.alert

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
    private const val CHANNEL_ID = "plus_alarm_like"

    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { silence() }
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    /**
     * Shows [builder] (made on its own channel, whose sound settings choose the ringing) as a
     * full-screen reminder for [screen], rings, and opens [screen] directly when the protection
     * service is on (Android then lets the app open a screen over others).
     */
    fun show(context: Context, id: Int, builder: NotificationCompat.Builder, screen: Intent, requestCode: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val soundChannel = builder.build().channelId
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Avisos como alarma", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "La pantalla de cada aviso. Suena aparte, con el sonido de su propio canal."
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        val open = PendingIntent.getActivity(context, requestCode, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        builder
            .setChannelId(CHANNEL_ID)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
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
        ring(context.applicationContext, soundChannel)
        if (GuardService.isRunning()) runCatching { context.startActivity(screen) }
    }

    /** Stops the ringing (answered, swiped away or left unanswered). */
    fun silence() {
        handler.removeCallbacks(timeout)
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    /** Rings with the sound chosen for [channelId] (or the alarm sound), as an alarm does. */
    private fun ring(context: Context, channelId: String?) {
        silence()
        val channel = channelId?.let { context.getSystemService(NotificationManager::class.java).getNotificationChannel(it) }
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return // that kind of reminder is turned off
        val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        player = listOfNotNull(channel?.sound, alarm, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .distinct()
            .firstNotNullOfOrNull { play(context, it) }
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
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 600, 400, 600, 1_000), 0)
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
    override fun onReceive(context: Context, intent: Intent) = AlarmLike.silence()
}
