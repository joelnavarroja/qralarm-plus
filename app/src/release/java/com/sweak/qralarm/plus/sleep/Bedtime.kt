package com.sweak.qralarm.plus.sleep

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.ui.PlusActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Bedtime reminder: counts back the chosen hours of sleep from the next alarm and reminds the
 * user a little before it is time for bed, and again at bedtime.
 */
object Bedtime {

    const val ACTION_REMIND = "com.sweak.qralarm.plus.BEDTIME"
    private const val EXTRA_AT_BEDTIME = "at_bedtime"
    private const val EXTRA_ALARM_AT = "alarm_at"

    private const val CHANNEL_ID = "despertar_bedtime"
    private const val NOTIFICATION_ID = 7_900
    private const val RC_HEADS_UP = 7_901
    private const val RC_BEDTIME = 7_902

    /** Minutes it usually takes to fall asleep, added in front of the hours of sleep. */
    private const val FALL_ASLEEP_MINUTES = 15

    fun bedtimeFor(prefs: PlusPrefs, alarmAt: Long): Long =
        alarmAt - (prefs.sleepMinutes + FALL_ASLEEP_MINUTES) * 60_000L

    /** Sets the two reminders for [nextAlarmAt] (0 = no alarm), replacing earlier ones. */
    fun reschedule(context: Context, nextAlarmAt: Long) {
        val prefs = PlusPrefs(context)
        prefs.bedtimeScheduledFor = nextAlarmAt
        cancel(context)
        if (!prefs.bedtimeEnabled || nextAlarmAt <= 0) return
        val now = System.currentTimeMillis()
        val bedtime = bedtimeFor(prefs, nextAlarmAt)
        val headsUp = bedtime - prefs.bedtimeLeadMinutes * 60_000L
        if (prefs.bedtimeLeadMinutes > 0 && headsUp > now) {
            set(context, RC_HEADS_UP, headsUp, atBedtime = false, alarmAt = nextAlarmAt)
        }
        if (bedtime > now) set(context, RC_BEDTIME, bedtime, atBedtime = true, alarmAt = nextAlarmAt)
    }

    private fun intent(context: Context, requestCode: Int, atBedtime: Boolean, alarmAt: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, BedtimeReceiver::class.java)
                .setAction(ACTION_REMIND)
                .putExtra(EXTRA_AT_BEDTIME, atBedtime)
                .putExtra(EXTRA_ALARM_AT, alarmAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun set(context: Context, requestCode: Int, at: Long, atBedtime: Boolean, alarmAt: Long) {
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            at,
            intent(context, requestCode, atBedtime, alarmAt)
        )
    }

    private fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(intent(context, RC_HEADS_UP, atBedtime = false, alarmAt = 0))
        alarmManager.cancel(intent(context, RC_BEDTIME, atBedtime = true, alarmAt = 0))
    }

    fun sleepLabel(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (m == 0) "$h h" else "$h h $m min"
    }

    fun timeLabel(millis: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

    internal fun remind(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        if (!prefs.bedtimeEnabled) return
        val alarmAt = intent.getLongExtra(EXTRA_ALARM_AT, 0)
        // The alarm may have moved since the reminder was set:
        if (alarmAt <= 0 || alarmAt != prefs.nextAlarmMillis) return
        val atBedtime = intent.getBooleanExtra(EXTRA_AT_BEDTIME, false)
        val bedtime = bedtimeFor(prefs, alarmAt)
        val sleep = sleepLabel(prefs.sleepMinutes)

        val title = if (atBedtime) "Hora de dormir" else "En ${prefs.bedtimeLeadMinutes} min, a la cama"
        val text = if (atBedtime) {
            "Luz apagada ya para dormir $sleep antes de la alarma de las ${timeLabel(alarmAt)}."
        } else {
            "A las ${timeLabel(bedtime)} en la cama para dormir $sleep. Baja la luz y deja las pantallas."
        }

        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(CHANNEL_ID) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Aviso para dormir", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        notificationManager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setTimeoutAfter(2 * 3_600_000L)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        RC_BEDTIME,
                        Intent(context, PlusActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .build()
        )
    }
}

class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Bedtime.ACTION_REMIND) Bedtime.remind(context, intent)
    }
}
