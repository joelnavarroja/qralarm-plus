package com.sweak.qralarm.plus.plan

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
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.ui.PlusActivity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.UUID
import kotlin.math.abs

/** One of the day's goals, with the time it is planned for (optional). */
@Serializable
data class Goal(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    /** Minute of the day, or -1 for no set time. */
    val minute: Int = -1,
    val done: Boolean = false
) {
    val hasTime: Boolean get() = minute >= 0
}

/** The goals of one day (yyyy-MM-dd). */
@Serializable
data class DayPlan(val day: String, val goals: List<Goal> = emptyList()) {
    /** The goals actually written, in their order of importance. */
    val written: List<Goal> get() = goals.filter { it.text.isNotBlank() }
}

/**
 * The day plan: up to three goals for today and for tomorrow, each with an optional time. A goal
 * with a time gets a reminder then, with a button to start a pomodoro on it.
 */
object DayPlans {

    const val MAX_GOALS = 3

    private const val ACTION_REMIND = "com.sweak.qralarm.plus.PLAN_REMIND"
    private const val ACTION_DONE = "com.sweak.qralarm.plus.PLAN_DONE"
    private const val EXTRA_DAY = "day"
    private const val EXTRA_GOAL = "goal"

    private const val CHANNEL_ID = "despertar_plan"
    private const val NOTIFICATION_ID = 7_970
    private const val RC_REMIND = 7_971
    private const val RC_OPEN = 7_972
    private const val RC_FOCUS = 7_973
    private const val RC_DONE = 7_974
    private const val KEEP_DAYS = 60

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** yyyy-MM-dd of today plus [offset] days, by the trusted clock. */
    fun dayKey(prefs: PlusPrefs, offset: Int = 0): String {
        val day = Calendar.getInstance().apply {
            timeInMillis = prefs.trustedNow()
            add(Calendar.DAY_OF_YEAR, offset)
        }
        return FocusLog.dayKey(day.timeInMillis)
    }

    fun loadAll(prefs: PlusPrefs): List<DayPlan> =
        prefs.planJson?.let {
            try {
                json.decodeFromString<List<DayPlan>>(it)
            } catch (_: Throwable) {
                null
            }
        } ?: emptyList()

    fun get(prefs: PlusPrefs, day: String): DayPlan = loadAll(prefs).firstOrNull { it.day == day } ?: DayPlan(day)

    fun today(prefs: PlusPrefs) = get(prefs, dayKey(prefs, 0))

    fun tomorrow(prefs: PlusPrefs) = get(prefs, dayKey(prefs, 1))

    /** Yesterday's goals left undone, to bring to today. */
    fun leftover(prefs: PlusPrefs): List<Goal> = get(prefs, dayKey(prefs, -1)).written.filter { !it.done }

    @Synchronized
    fun save(context: Context, plan: DayPlan) {
        val prefs = PlusPrefs(context)
        val cutoff = dayKey(prefs, -KEEP_DAYS)
        val others = loadAll(prefs).filter { it.day != plan.day && it.day >= cutoff }
        val goals = plan.goals.take(MAX_GOALS)
        val all = if (goals.none { it.text.isNotBlank() }) others else others + plan.copy(goals = goals)
        prefs.planJson = json.encodeToString(all.sortedBy { it.day })
        reschedule(context)
    }

    fun setDone(context: Context, day: String, goalId: String, done: Boolean) {
        val prefs = PlusPrefs(context)
        val plan = get(prefs, day)
        save(context, plan.copy(goals = plan.goals.map { if (it.id == goalId) it.copy(done = done) else it }))
    }

    /** "10:30", or null without a time. */
    fun timeLabel(goal: Goal): String? = if (goal.hasTime) AppBlocker.minuteLabel(goal.minute) else null

    // --- Reminders ----------------------------------------------------------------------------

    private class Next(val day: String, val goal: Goal, val at: Long)

    /** The phone-clock time of [goal] on [offset] days from today. */
    private fun wallTime(prefs: PlusPrefs, offset: Int, goal: Goal): Long {
        val at = Calendar.getInstance().apply {
            timeInMillis = prefs.trustedNow()
            add(Calendar.DAY_OF_YEAR, offset)
            set(Calendar.HOUR_OF_DAY, goal.minute / 60)
            set(Calendar.MINUTE, goal.minute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return at.timeInMillis - prefs.clockOffset
    }

    private fun next(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Next? {
        var best: Next? = null
        for (offset in 0..1) {
            val day = dayKey(prefs, offset)
            for (goal in get(prefs, day).written) {
                if (!goal.hasTime || goal.done) continue
                val at = wallTime(prefs, offset, goal)
                if (at > now && (best == null || at < best.at)) best = Next(day, goal, at)
            }
        }
        return best
    }

    private fun remindIntent(context: Context, day: String, goalId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        RC_REMIND,
        Intent(context, PlanReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_DAY, day)
            .putExtra(EXTRA_GOAL, goalId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Sets the reminder of the next goal with a time, replacing the one set before. */
    fun reschedule(context: Context) {
        val prefs = PlusPrefs(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(remindIntent(context, "", ""))
        val next = next(prefs)
        prefs.planReminderAt = next?.at ?: 0L
        if (next == null) return
        val intent = remindIntent(context, next.day, next.goal.id)
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, intent)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, intent)
        }
    }

    /** Called now and then by the guard: sets the reminder again if it is missing or outdated. */
    fun ensureScheduled(context: Context) {
        val prefs = PlusPrefs(context)
        if ((next(prefs)?.at ?: 0L) != prefs.planReminderAt) reschedule(context)
    }

    internal fun remind(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        val day = intent.getStringExtra(EXTRA_DAY).orEmpty()
        val goalId = intent.getStringExtra(EXTRA_GOAL).orEmpty()
        reschedule(context) // the next one
        val goal = get(prefs, day).goals.firstOrNull { it.id == goalId } ?: return
        if (goal.done || goal.text.isBlank() || !goal.hasTime || day != dayKey(prefs, 0)) return
        if (abs(System.currentTimeMillis() - wallTime(prefs, 0, goal)) > 10 * 60_000L) return // changed meanwhile
        if (Pomodoro.isFocus(prefs) && prefs.focusGoalId == goal.id) return // already on it

        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Objetivos del día", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val text = if (Pomodoro.isFocus(prefs)) "Lo tenías para las ${timeLabel(goal)}. Cuando acabe este pomodoro, a por ello."
        else "Lo tenías para las ${timeLabel(goal)}. Un pomodoro y empiezas con buen pie."
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setContentTitle("Ahora: ${goal.text}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 3_600_000L)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    RC_OPEN,
                    Intent(context, PlusActivity::class.java)
                        .putExtra(PlusActivity.EXTRA_OPEN, "plan")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        if (!Pomodoro.isRunning(prefs) || prefs.focusPhase == Pomodoro.BREAK) {
            builder.addAction(0, "Empezar pomodoro", Pomodoro.startIntent(context, goal.text, goal.id, RC_FOCUS))
        }
        builder.addAction(
            0,
            "Hecho",
            PendingIntent.getBroadcast(
                context,
                RC_DONE,
                Intent(context, PlanReceiver::class.java)
                    .setAction(ACTION_DONE)
                    .putExtra(EXTRA_DAY, day)
                    .putExtra(EXTRA_GOAL, goal.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        try {
            manager.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            /* notifications not allowed */
        }
    }

    internal fun markDone(context: Context, intent: Intent) {
        setDone(context, intent.getStringExtra(EXTRA_DAY).orEmpty(), intent.getStringExtra(EXTRA_GOAL).orEmpty(), true)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    /** Called when a pomodoro starts: hides the reminder it answers. */
    fun dismissReminder(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    internal const val REMIND = ACTION_REMIND
    internal const val DONE = ACTION_DONE
}

class PlanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            DayPlans.REMIND -> DayPlans.remind(context, intent)
            DayPlans.DONE -> DayPlans.markDone(context, intent)
        }
    }
}
