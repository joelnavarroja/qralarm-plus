package com.sweak.qralarm.plus.sleep

import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.alert.ReminderActivity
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
import com.sweak.qralarm.plus.focus.BlockSchedule
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.ui.PlusActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Bedtime reminder: counts back the chosen hours of sleep from the next alarm, or uses a fixed
 * time for each night of the week, and reminds the user a little before bedtime and at bedtime.
 */
object Bedtime {

    const val ACTION_REMIND = "com.sweak.qralarm.plus.BEDTIME"
    private const val EXTRA_AT_BEDTIME = "at_bedtime"
    private const val EXTRA_BEDTIME_AT = "bedtime_at"

    private const val CHANNEL_ID = "despertar_bedtime"
    private const val NOTIFICATION_ID = 7_900
    private const val RC_HEADS_UP = 7_901
    private const val RC_BEDTIME = 7_902
    private const val RC_ALERT = 7_903
    const val ALERT_CHANNEL_ID = "plus_bedtime_alert"

    /** The bedtime reminder's channel (its sound is chosen in Sonido). */
    fun ensureAlertChannel(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(ALERT_CHANNEL_ID) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(ALERT_CHANNEL_ID, "Aviso para dormir", NotificationManager.IMPORTANCE_HIGH)
            )
            notificationManager.deleteNotificationChannel(CHANNEL_ID) // the old, quieter one
        }
    }

    const val MODE_ALARM = "alarm"
    const val MODE_FIXED = "fixed"

    /** Fixed bedtimes before this minute of the day are after midnight: "Friday 00:30" is early Saturday. */
    const val AFTER_MIDNIGHT_UNTIL = 6 * 60

    val DAY_NAMES = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

    fun isFixed(prefs: PlusPrefs) = prefs.bedtimeMode == MODE_FIXED

    fun bedtimeFor(prefs: PlusPrefs, alarmAt: Long): Long =
        alarmAt - (prefs.sleepMinutes + prefs.fallAsleepMinutes) * 60_000L

    /**
     * The coming bedtime, or 0: counted back from [nextAlarmAt], or the first fixed bedtime
     * after [after].
     */
    fun nextBedtime(prefs: PlusPrefs, nextAlarmAt: Long, after: Long = System.currentTimeMillis()): Long {
        if (!isFixed(prefs)) return if (nextAlarmAt > 0) bedtimeFor(prefs, nextAlarmAt) else 0
        val minutes = prefs.bedtimeDayMinutes
        val mask = prefs.bedtimeDaysMask
        var best = 0L
        for (offset in -1..7) { // from yesterday: its bedtime may be after midnight
            val night = Calendar.getInstance().apply {
                timeInMillis = after
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val index = BlockSchedule.dayIndex(night)
            if (mask and (1 shl index) == 0) continue
            val minute = minutes[index]
            night.set(Calendar.HOUR_OF_DAY, minute / 60)
            night.set(Calendar.MINUTE, minute % 60)
            night.set(Calendar.SECOND, 0)
            night.set(Calendar.MILLISECOND, 0)
            if (minute < AFTER_MIDNIGHT_UNTIL) night.add(Calendar.DAY_OF_YEAR, 1)
            val at = night.timeInMillis
            if (at > after && (best == 0L || at < best)) best = at
        }
        return best
    }

    /** Minutes asleep between [bedtime] and the alarm, or null if the alarm is not that night. */
    fun sleepUntilAlarm(prefs: PlusPrefs, bedtime: Long, alarmAt: Long): Int? {
        if (bedtime <= 0 || alarmAt <= bedtime || alarmAt - bedtime > 16 * 3_600_000L) return null
        return ((alarmAt - bedtime) / 60_000L).toInt() - prefs.fallAsleepMinutes
    }

    /** "A la cama a las 23:15 · dormir 7 h 30 min", or null without a coming bedtime. */
    fun summary(prefs: PlusPrefs, nextAlarmAt: Long, now: Long = System.currentTimeMillis()): String? {
        val bedtime = nextBedtime(prefs, nextAlarmAt, now)
        if (bedtime <= 0) return null
        val sleep = sleepUntilAlarm(prefs, bedtime, nextAlarmAt)
        return "A la cama ${whenLabel(bedtime, now)}" + (sleep?.let { " · dormir ${sleepLabel(it)}" } ?: "")
    }

    /** "a las 23:15" for tonight, "el martes a las 23:15" further ahead. */
    fun whenLabel(at: Long, now: Long = System.currentTimeMillis()): String {
        if (at - now < 20 * 3_600_000L) return "a las ${timeLabel(at)}"
        val calendar = Calendar.getInstance().apply { timeInMillis = at }
        // A bedtime after midnight belongs to the night before.
        if (calendar.get(Calendar.HOUR_OF_DAY) * 60 < AFTER_MIDNIGHT_UNTIL) calendar.add(Calendar.DAY_OF_YEAR, -1)
        return "el ${DAY_NAMES[BlockSchedule.dayIndex(calendar)].lowercase()} a las ${timeLabel(at)}"
    }

    /** Sets the two reminders for the coming bedtime, replacing earlier ones. */
    fun reschedule(context: Context, nextAlarmAt: Long) {
        val prefs = PlusPrefs(context)
        prefs.bedtimeScheduledFor = nextAlarmAt
        cancel(context)
        if (!prefs.bedtimeEnabled) return
        val now = System.currentTimeMillis()
        val bedtime = nextBedtime(prefs, nextAlarmAt, now)
        if (bedtime <= now) return
        val headsUp = bedtime - prefs.bedtimeLeadMinutes * 60_000L
        if (prefs.bedtimeLeadMinutes > 0 && headsUp > now) {
            set(context, RC_HEADS_UP, headsUp, atBedtime = false, bedtimeAt = bedtime)
        }
        set(context, RC_BEDTIME, bedtime, atBedtime = true, bedtimeAt = bedtime)
    }

    private fun intent(context: Context, requestCode: Int, atBedtime: Boolean, bedtimeAt: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, BedtimeReceiver::class.java)
                .setAction(ACTION_REMIND)
                .putExtra(EXTRA_AT_BEDTIME, atBedtime)
                .putExtra(EXTRA_BEDTIME_AT, bedtimeAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun set(context: Context, requestCode: Int, at: Long, atBedtime: Boolean, bedtimeAt: Long) {
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            at,
            intent(context, requestCode, atBedtime, bedtimeAt)
        )
    }

    private fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(intent(context, RC_HEADS_UP, atBedtime = false, bedtimeAt = 0))
        alarmManager.cancel(intent(context, RC_BEDTIME, atBedtime = true, bedtimeAt = 0))
    }

    fun sleepLabel(minutes: Int): String {
        val h = minutes.coerceAtLeast(0) / 60
        val m = minutes.coerceAtLeast(0) % 60
        return if (m == 0) "$h h" else "$h h $m min"
    }

    fun timeLabel(millis: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

    internal fun remind(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        if (!prefs.bedtimeEnabled) return
        val bedtime = intent.getLongExtra(EXTRA_BEDTIME_AT, 0)
        val atBedtime = intent.getBooleanExtra(EXTRA_AT_BEDTIME, false)
        val now = System.currentTimeMillis()
        // A fixed bedtime: set tomorrow's reminders now that tonight's is done.
        if (atBedtime && isFixed(prefs)) reschedule(context, prefs.nextAlarmMillis)
        // The night routine is already done, earlier than usual: nobody needs to be sent to bed.
        if (com.sweak.qralarm.plus.routine.NightRoutine.doneTonight(prefs)) return
        // The alarm or the bedtimes may have changed since the reminder was set:
        val alarmAt = prefs.nextAlarmMillis
        val expected = nextBedtime(prefs, alarmAt, now - 5 * 60_000L)
        if (bedtime <= 0 || kotlin.math.abs(expected - bedtime) > 60_000L) return
        // The night routine starts with this heads-up and its alert already says it: one screen, not two.
        if (!atBedtime && prefs.nightRoutineEnabled && prefs.nightStartMinute < 0) {
            val routineNow = prefs.routineActive && prefs.routineKind == com.sweak.qralarm.plus.routine.RoutineKind.NIGHT.key
            if (routineNow || kotlin.math.abs(prefs.nightScheduledAt - now) < 2 * 60_000L) return
        }
        val sleep = sleepUntilAlarm(prefs, bedtime, alarmAt)?.let { sleepLabel(it) }

        val title = if (atBedtime) "Hora de dormir" else "En ${prefs.bedtimeLeadMinutes} min, a la cama"
        val text = if (atBedtime) {
            if (sleep != null) "Luz apagada ya para dormir $sleep antes de la alarma de las ${timeLabel(alarmAt)}."
            else "Luz apagada ya: mañana lo agradecerás."
        } else {
            val planDay = FocusLog.dayKey(bedtime + prefs.clockOffset + 8 * 3_600_000L)
            val noPlan = DayPlans.get(prefs, planDay).written.isEmpty()
            "A las ${timeLabel(bedtime)} en la cama" + (sleep?.let { " para dormir $it" } ?: "") +
                ". Baja la luz y deja las pantallas." + if (noPlan) " Antes, apunta tus 3 objetivos de mañana." else ""
        }

        ensureAlertChannel(context)
        val builder = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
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
        val screen = ReminderActivity.intent(
            context,
            ReminderActivity.KIND_BEDTIME,
            ALERT_CHANNEL_ID,
            NOTIFICATION_ID,
            title,
            text,
            primary = if (!atBedtime && DayPlans.get(prefs, FocusLog.dayKey(bedtime + prefs.clockOffset + 8 * 3_600_000L)).written.isEmpty())
                ReminderActivity.Answer("Apuntar los objetivos de mañana", ReminderActivity.open(DayPlans.PLAN_TOMORROW)) else null,
            close = if (atBedtime) "A dormir" else "Entendido"
        )
        AlarmLike.show(context, NOTIFICATION_ID, builder, screen, RC_ALERT)
    }
}

class BedtimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Bedtime.ACTION_REMIND) Bedtime.remind(context, intent)
    }
}
