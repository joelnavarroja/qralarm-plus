package com.sweak.qralarm.plus.stats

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
import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.alert.ReminderActivity
import com.sweak.qralarm.plus.focus.PauseGate
import com.sweak.qralarm.plus.mind.Creed
import com.sweak.qralarm.plus.mind.Moment
import com.sweak.qralarm.plus.mind.Moments
import com.sweak.qralarm.plus.plan.DayPlans
import java.util.Calendar

/** The week at a glance, on Sundays: what went well (first) and what is left. */
object WeekSummary {

    private const val CHANNEL_ID = "plus_week"
    private const val NOTIFICATION_ID = 7_995
    private const val RC_FIRE = 7_996
    private const val RC_ALERT = 7_997

    class Day(val key: String, val letter: String, val wins: DayWins, val goals: Int, val goalsDone: Int, val pomodoros: Int, val isToday: Boolean)

    class Week(
        val days: List<Day>,
        val moments: List<Moment>,
        val pending: List<String>,
        val pausesClosed: Int,
        val creedStreak: Int
    ) {
        val daysWon get() = days.count { it.wins.won }
        val goals get() = days.sumOf { it.goals }
        val goalsDone get() = days.sumOf { it.goalsDone }
        val pomodoros get() = days.sumOf { it.pomodoros }
        val best get() = days.filter { it.wins.achieved > 0 }.maxByOrNull { it.wins.achieved * 10 + it.goalsDone }
    }

    private val LETTERS = mapOf(
        Calendar.MONDAY to "L", Calendar.TUESDAY to "M", Calendar.WEDNESDAY to "X", Calendar.THURSDAY to "J",
        Calendar.FRIDAY to "V", Calendar.SATURDAY to "S", Calendar.SUNDAY to "D"
    )

    /** The last 7 days, today included. */
    fun compute(prefs: PlusPrefs): Week {
        val log = FocusLog.load(prefs)
        val days = (-6..0).map { offset ->
            val key = DayPlans.dayKey(prefs, offset)
            val plan = DayPlans.get(prefs, key).written
            val weekday = Calendar.getInstance().apply { timeInMillis = prefs.trustedNow(); add(Calendar.DAY_OF_YEAR, offset) }
                .get(Calendar.DAY_OF_WEEK)
            Day(
                key = key,
                letter = LETTERS[weekday].orEmpty(),
                wins = Wins.forDay(prefs, key),
                goals = plan.size,
                goalsDone = plan.count { it.done },
                pomodoros = FocusLog.doneOn(log, key).size,
                isToday = offset == 0
            )
        }
        val from = PauseGate.startOfToday() - 6 * 86_400_000L
        val pending = days.dropLast(1).flatMap { d -> DayPlans.get(prefs, d.key).written.filter { !it.done }.map { it.text.trim() } }
            .distinct()
            .filterNot { text -> DayPlans.today(prefs).written.any { it.done && it.text.trim() == text } }
            .take(6)
        return Week(
            days = days,
            moments = Moments.load(prefs).filter { it.at >= from }.sortedByDescending { it.at },
            pending = pending,
            pausesClosed = PauseGate.count(prefs, from).first,
            creedStreak = Creed.streak(prefs)
        )
    }

    fun headline(prefs: PlusPrefs): String {
        val week = compute(prefs)
        return "${week.daysWon} de 7 días ganados · ${week.goalsDone} objetivos · ${week.pomodoros} pomodoros"
    }

    private fun fireIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, RC_FIRE, Intent(context, WeekReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Next Sunday at the chosen time (today if it is Sunday and not yet that time). */
    fun schedule(context: Context) {
        val prefs = PlusPrefs(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(fireIntent(context))
        if (!prefs.weekSummary) return
        val now = System.currentTimeMillis()
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, prefs.weekSummaryMinute / 60)
            set(Calendar.MINUTE, prefs.weekSummaryMinute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            while (get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY || timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(context))
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fireIntent(context))
        }
    }

    /** Sunday's summary, like every reminder: full screen. */
    fun notify(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.weekSummary) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Resumen de la semana", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "El domingo, cómo ha ido tu semana."
            }
        )
        val week = compute(prefs)
        val title = when {
            week.daysWon >= 5 -> "Semanón: ${week.daysWon} de 7 días ganados"
            week.daysWon > 0 -> "Tu semana: ${week.daysWon} de 7 días ganados"
            else -> "Tu semana"
        }
        val text = listOfNotNull(
            if (week.goals > 0) "${week.goalsDone} de ${week.goals} objetivos" else null,
            if (week.pomodoros > 0) "${week.pomodoros} pomodoros" else null,
            if (week.moments.isNotEmpty()) "${week.moments.size} momentos guardados" else null,
            if (week.pausesClosed > 0) "${week.pausesClosed} distracciones evitadas" else null
        ).joinToString(" · ").ifBlank { "Mira cómo ha ido y prepara la siguiente." }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setTimeoutAfter(6 * 3_600_000L)
        val screen = ReminderActivity.intent(
            context,
            ReminderActivity.KIND_WEEK,
            CHANNEL_ID,
            NOTIFICATION_ID,
            title,
            text,
            primary = ReminderActivity.Answer("Hacer mi revisión semanal", ReminderActivity.open("review")),
            secondary = ReminderActivity.Answer("Solo ver mi semana", ReminderActivity.open("week")),
            close = "Luego"
        )
        AlarmLike.show(context, NOTIFICATION_ID, builder, screen, RC_ALERT, canRepeat = false)
    }
}

class WeekReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WeekSummary.notify(context)
        WeekSummary.schedule(context)
    }
}
