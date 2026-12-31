package com.sweak.qralarm.plus.guard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.sweak.qralarm.plus.PlusPrefs
import java.util.concurrent.TimeUnit
import com.sweak.qralarm.R

/** "Protection was switched off": shown if the guard stops while it should be protecting. */
object GuardAlert {

    private const val CHANNEL_ID = "despertar_guard"
    private const val NOTIFICATION_ID = 7_300

    private const val WORK = "guard-reminder"

    // Schedule after a real connection. A short disconnect during an update is normal.
    fun monitor(context: Context, enabled: Boolean) {
        runCatching {
            val manager = WorkManager.getInstance(context)
            if (enabled) manager.enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<GuardReminderWorker>(1, TimeUnit.HOURS)
                    .setInitialDelay(15, TimeUnit.MINUTES).build()
            ) else manager.cancelUniqueWork(WORK)
        }
    }

    fun guardStopped(context: Context, reminder: Boolean = false) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Protección apagada", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        if (reminder && manager.activeNotifications.any { it.id == NOTIFICATION_ID }) return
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
            .setOnlyAlertOnce(true)
            .setOngoing(!reminder)
            .setAutoCancel(reminder)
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

class GuardReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val context = applicationContext
        val prefs = PlusPrefs(context)
        if (!prefs.guardReminders || GuardService.isRunning() ||
            System.currentTimeMillis() < prefs.updateExemptUntil) return Result.success()
        // Give Android time to bind the service after boot or process startup.
        if (runAttemptCount == 0) return Result.retry()
        runCatching { kotlinx.coroutines.runBlocking { GuardWatch.look(context, upFor = TimeUnit.HOURS.toMillis(1)) } }
        val state = context.getSharedPreferences("guard_alerts", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!GuardService.isRunning() && now - state.getLong("last", 0L) >= TimeUnit.DAYS.toMillis(1)) {
            GuardAlert.guardStopped(context, reminder = true)
            state.edit().putLong("last", now).apply()
        }
        return Result.success()
    }
}
