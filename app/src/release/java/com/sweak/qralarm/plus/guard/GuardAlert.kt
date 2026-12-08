package com.sweak.qralarm.plus.guard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R

/** "Protection was switched off": shown if the guard stops while it should be protecting. */
object GuardAlert {

    private const val CHANNEL_ID = "despertar_guard"
    private const val NOTIFICATION_ID = 7_300

    fun guardStopped(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Protección apagada", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            GuardService.settingsIntent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle("La protección de Despertar se ha apagado")
            .setContentText("Vuelve a activarla: sin ella no hay bloqueo de apps ni alarma blindada.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Vuelve a activarla: sin ella no hay bloqueo de apps ni alarma blindada. " +
                        "La alarma sonará igual."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .addAction(0, "Activar", open)
            .setOngoing(true)
            .build()
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            /* notifications not allowed */
        }
    }

    fun clear(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }
}
