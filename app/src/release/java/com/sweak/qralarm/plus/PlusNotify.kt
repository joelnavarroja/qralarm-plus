package com.sweak.qralarm.plus

import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context

/**
 * One look for every notification of the app, and its channels sorted into three groups in the
 * phone's notification settings (instead of a long loose list).
 */
object PlusNotify {

    /** Warm gold: the app's colour on every notification. */
    const val ACCENT = 0xFFF2B33D.toInt()

    private const val GROUP_ALERTS = "plus_group_alerts"
    private const val GROUP_RUNNING = "plus_group_running"
    private const val GROUP_APP = "plus_group_app"

    private val GROUPS = mapOf(
        "plus_alarm_like_v2" to GROUP_ALERTS,
        "despertar_plan" to GROUP_ALERTS,
        "plus_bedtime_alert" to GROUP_ALERTS,
        "despertar_focus_done" to GROUP_ALERTS,
        "despertar_wake_check" to GROUP_ALERTS,
        "plus_week" to GROUP_ALERTS,
        "despertar_routine" to GROUP_RUNNING,
        "despertar_focus_running" to GROUP_RUNNING,
        "despertar_guard" to GROUP_APP,
        "despertar_updates" to GROUP_APP
    )

    /**
     * Makes a reminder feel like yours: a photo of your vision board (a different one each day) or
     * of the prize you are after, big when the notification opens, and how many days you have won.
     */
    fun dress(context: Context, builder: androidx.core.app.NotificationCompat.Builder, text: String) {
        runCatching {
            val prefs = PlusPrefs(context)
            val vision = com.sweak.qralarm.plus.mind.VisionBoard.photos(context)
            val file = vision.takeIf { it.isNotEmpty() }?.let { it[Math.floorMod((System.currentTimeMillis() / 86_400_000L).toInt(), it.size)] }
                ?: com.sweak.qralarm.plus.stats.Rewards.next(prefs)?.reward?.photo?.let { com.sweak.qralarm.plus.stats.Rewards.photoFile(context, it) }
            if (file != null) {
                val picture = decode(file, 960)
                val thumb = decode(file, 192)
                if (picture != null) {
                    builder.setStyle(
                        androidx.core.app.NotificationCompat.BigPictureStyle()
                            .bigPicture(picture)
                            .bigLargeIcon(null as android.graphics.Bitmap?)
                            .setSummaryText(text)
                    )
                    if (thumb != null) builder.setLargeIcon(thumb)
                }
            }
            val won = com.sweak.qralarm.plus.stats.Rewards.status(prefs).won
            if (won > 1) builder.setSubText("🔥 $won días ganados")
        }
    }

    /** [file] scaled down to about [size] px on its long side. */
    private fun decode(file: java.io.File, size: Int): android.graphics.Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
        return android.graphics.BitmapFactory.decodeFile(file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Creates the groups and puts every channel that has none yet in its group. */
    fun organize(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.createNotificationChannelGroups(
                listOf(
                    NotificationChannelGroup(GROUP_ALERTS, "Avisos"),
                    NotificationChannelGroup(GROUP_RUNNING, "En marcha"),
                    NotificationChannelGroup(GROUP_APP, "La app")
                )
            )
            // A channel left behind by an older version would only add noise:
            manager.deleteNotificationChannel("despertar_bedtime")
            manager.notificationChannels.forEach { channel ->
                val group = GROUPS[channel.id] ?: return@forEach
                if (channel.group == null) {
                    channel.group = group
                    manager.createNotificationChannel(channel)
                }
            }
        }
    }
}
