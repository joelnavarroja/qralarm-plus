package com.sweak.qralarm.plus.plan

import com.sweak.qralarm.plus.mind.Quotes
import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.alert.ReminderActivity
import com.sweak.qralarm.plus.mind.Quote
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.ui.PlusActivity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.UUID
import kotlin.math.abs

/** A small step of a goal: what to do first when the whole of it looks too big. */
@Serializable
data class SubStep(val id: String = UUID.randomUUID().toString(), val text: String, val done: Boolean = false)

/** One of the day's goals, with the time it is planned for (optional). */
@Serializable
data class Goal(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    /** Minute of the day, or -1 for no set time. */
    val minute: Int = -1,
    val done: Boolean = false,
    /** Optional: the goal split into small steps, in order. */
    val steps: List<SubStep> = emptyList(),
    /** Left undone on another day and brought here. */
    val missed: Boolean = false
) {
    val hasTime: Boolean get() = minute >= 0
    val nextStep: SubStep? get() = steps.firstOrNull { !it.done }
    /** "paso 2 de 4: Escribir la intro", or null with no step left to do. */
    val nextStepLine: String? get() = nextStep?.let { "${stepPosition(it.id)}: ${it.text}" }

    /** "paso 2 de 4" */
    fun stepPosition(stepId: String): String = "paso ${steps.indexOfFirst { it.id == stepId } + 1} de ${steps.size}"

    /** With one step ticked (or not): the last one finishes the goal, and unticking one reopens it. */
    fun withStep(stepId: String, done: Boolean): Goal {
        val changed = steps.map { if (it.id == stepId) it.copy(done = done) else it }
        return copy(steps = changed, done = changed.isNotEmpty() && changed.all { it.done })
    }
}

/** The goals of one day (yyyy-MM-dd). */
@Serializable
data class DayPlan(
    val day: String,
    val goals: List<Goal> = emptyList(),
    /** Smaller things «if there is time»: they do not count for winning the day. */
    val extras: List<Goal> = emptyList()
) {
    /** The goals actually written, in their order of importance. */
    val written: List<Goal> get() = goals.filter { it.text.isNotBlank() }
    val extrasWritten: List<Goal> get() = extras.filter { it.text.isNotBlank() }
    /** Everything to do that day: any of them may have a time, a reminder and a pomodoro. */
    val tasks: List<Goal> get() = written + extrasWritten

    /** Tasks at the same time are reminded one after another, a minute apart, so none is lost. */
    fun turn(goal: Goal): Int = tasks.takeWhile { it.id != goal.id }.count { it.minute == goal.minute }

    fun isExtra(goalId: String): Boolean = extras.any { it.id == goalId }
}

/**
 * The day plan: up to three goals for today and for tomorrow, each with an optional time. A goal
 * with a time gets a reminder then, with a button to start a pomodoro on it.
 */
object DayPlans {

    const val MAX_GOALS = 3
    const val MAX_EXTRAS = 12
    const val MAX_STEPS = 6

    private const val ACTION_REMIND = "com.sweak.qralarm.plus.PLAN_REMIND"
    private const val ACTION_DONE = "com.sweak.qralarm.plus.PLAN_DONE"
    private const val EXTRA_DAY = "day"
    private const val EXTRA_GOAL = "goal"

    private const val CHANNEL_ID = "despertar_plan"
    internal const val CHANNEL = CHANNEL_ID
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

    @Synchronized
    fun save(context: Context, plan: DayPlan) {
        val prefs = PlusPrefs(context)
        val cutoff = dayKey(prefs, -KEEP_DAYS)
        val saved = loadAll(prefs)
        val others = saved.filter { it.day != plan.day && it.day >= cutoff }
        val goals = plan.goals.take(MAX_GOALS)
        val extras = plan.extrasWritten.take(MAX_EXTRAS)
        val all = if (goals.none { it.text.isNotBlank() } && extras.isEmpty()) others
        else others + plan.copy(goals = goals, extras = extras)
        prefs.planJson = json.encodeToString(all.sortedBy { it.day })
        reschedule(context)
        // The pomodoro's notification says the step it is on.
        val focusId = prefs.focusGoalId
        fun step(of: DayPlan?) = of?.tasks?.firstOrNull { it.id == focusId }?.nextStepLine
        if (focusId.isNotBlank() && step(saved.firstOrNull { it.day == plan.day }) != step(plan)) Pomodoro.stepChanged(context)
    }

    /** [day] plus [days] ("yyyy-MM-dd"). */
    fun addDays(day: String, days: Int): String = runCatching {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val c = Calendar.getInstance().apply { time = f.parse(day)!!; add(Calendar.DAY_OF_YEAR, days) }
        f.format(c.time)
    }.getOrDefault(day)

    /**
     * A goal left undone goes to another day ([days] after [fromDay]), reworded as [text]: as one
     * of its goals if there is room, else among its extras. The day it was missed stays as it was.
     * Returns true when it went in as a goal.
     */
    fun moveGoal(context: Context, fromDay: String, text: String, days: Int, minute: Int = -1): Boolean {
        val prefs = PlusPrefs(context)
        val target = get(prefs, addDays(fromDay, days))
        if (target.tasks.any { it.text.equals(text, ignoreCase = true) }) return true
        val asGoal = target.written.size < MAX_GOALS
        val goal = again(get(prefs, fromDay), text, minute)
        save(context, if (asGoal) target.copy(goals = target.written + goal) else target.copy(extras = target.extrasWritten + goal))
        return asGoal
    }

    /** What was left undone in [from], to try again: with the steps it had, if it still says the same. */
    internal fun again(from: DayPlan, text: String, minute: Int): Goal = Goal(
        text = text.trim(),
        minute = minute,
        steps = from.tasks.firstOrNull { it.text.trim().equals(text.trim(), ignoreCase = true) }?.steps.orEmpty(),
        missed = true
    )

    /** Ticks a step of a goal. Returns true when that finishes the goal. */
    fun setStep(context: Context, day: String, goalId: String, stepId: String, done: Boolean): Boolean {
        val plan = get(PlusPrefs(context), day)
        val before = plan.tasks.firstOrNull { it.id == goalId } ?: return false
        val after = before.withStep(stepId, done)
        save(context, plan.copy(
            goals = plan.goals.map { if (it.id == goalId) after else it },
            extras = plan.extras.map { if (it.id == goalId) after else it }
        ))
        return after.done && !before.done
    }

    fun setDone(context: Context, day: String, goalId: String, done: Boolean) {
        val prefs = PlusPrefs(context)
        val plan = get(prefs, day)
        save(context, plan.copy(
            goals = plan.goals.map { if (it.id == goalId) it.copy(done = done) else it },
            extras = plan.extras.map { if (it.id == goalId) it.copy(done = done) else it }
        ))
    }

    /** "10:30", or null without a time. */
    fun timeLabel(goal: Goal): String? = if (goal.hasTime) AppBlocker.minuteLabel(goal.minute) else null

    // --- Reminders ----------------------------------------------------------------------------

    private const val ACTION_REVIEW = "com.sweak.qralarm.plus.PLAN_REVIEW"
    private const val ACTION_CARRY = "com.sweak.qralarm.plus.PLAN_CARRY"
    private const val EXTRA_EARLY = "early"
    private const val EXTRA_SNOOZED = "snoozed"
    private const val RC_SNOOZE = 7_979
    private const val RC_ALERT = 7_980
    private const val RC_REVIEW_ALERT = 7_981
    const val SNOOZE_MINUTES = 10
    private const val REVIEW_NOTIFICATION_ID = 7_975
    private const val RC_REVIEW = 7_976
    private const val RC_REVIEW_OPEN = 7_977
    private const val RC_CARRY = 7_978

    /** A goal reminder: at its time, or [early] (the heads-up some minutes before). */
    private class Next(val day: String, val goal: Goal, val at: Long, val early: Boolean)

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
        if (!prefs.planRemind) return null
        val lead = prefs.planLeadMinutes * 60_000L
        var best: Next? = null
        fun consider(candidate: Next) {
            if (candidate.at > now && (best == null || candidate.at < best!!.at)) best = candidate
        }
        for (offset in 0..1) {
            val day = dayKey(prefs, offset)
            val plan = get(prefs, day)
            for (goal in plan.tasks) {
                if (!goal.hasTime || goal.done) continue
                val at = wallTime(prefs, offset, goal) + plan.turn(goal) * 60_000L
                if (lead > 0) consider(Next(day, goal, at - lead, early = true))
                consider(Next(day, goal, at, early = false))
            }
        }
        return best
    }

    /** The next review time (phone clock): today's if still to come and not shown, else tomorrow's. */
    private fun nextReview(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Long? {
        if (!prefs.planReview) return null
        val minute = prefs.planReviewMinute
        for (offset in 0..1) {
            if (offset == 0 && prefs.planReviewDay == dayKey(prefs, 0)) continue
            val at = wallTime(prefs, offset, Goal(minute = minute))
            if (at > now) return at
        }
        return null
    }

    private fun remindIntent(context: Context, day: String, goalId: String, early: Boolean): PendingIntent = PendingIntent.getBroadcast(
        context,
        RC_REMIND,
        Intent(context, PlanReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_DAY, day)
            .putExtra(EXTRA_GOAL, goalId)
            .putExtra(EXTRA_EARLY, early),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun reviewIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        RC_REVIEW,
        Intent(context, PlanReceiver::class.java).setAction(ACTION_REVIEW),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun setAlarm(alarmManager: AlarmManager, at: Long, intent: PendingIntent) {
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    /** Sets the next goal reminder and the evening review, replacing the ones set before. */
    fun reschedule(context: Context) {
        val prefs = PlusPrefs(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        alarmManager.cancel(remindIntent(context, "", "", false))
        val next = next(prefs)
        prefs.planReminderAt = next?.at ?: 0L
        if (next != null) setAlarm(alarmManager, next.at, remindIntent(context, next.day, next.goal.id, next.early))

        alarmManager.cancel(reviewIntent(context))
        val review = nextReview(prefs)
        prefs.planReviewAt = review ?: 0L
        if (review != null) setAlarm(alarmManager, review, reviewIntent(context))
        PlanWidget.update(context)
    }

    /** Called now and then by the guard: sets the reminders again if missing or outdated. */
    fun ensureScheduled(context: Context) {
        val prefs = PlusPrefs(context)
        if ((next(prefs)?.at ?: 0L) != prefs.planReminderAt || (nextReview(prefs) ?: 0L) != prefs.planReviewAt) {
            reschedule(context)
        }
    }

    /** "Próximo aviso: hoy a las 10:20 · Llamar a Marta", or null when none is set. */
    fun nextReminderLabel(prefs: PlusPrefs): String? {
        val next = next(prefs) ?: return null
        val day = if (next.day == dayKey(prefs, 0)) "hoy" else "mañana"
        val time = AppBlocker.minuteLabel(
            Calendar.getInstance().apply { timeInMillis = next.at + prefs.clockOffset }
                .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        )
        return "Próximo aviso: $day a las $time · ${next.goal.text}"
    }

    private fun channel(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Plan del día", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Te avisa a la hora de cada objetivo o tarea y por la noche para repasar el día."
                }
            )
        }
        return manager
    }

    /** The system page where the sound of these notifications is chosen. */
    fun channelSettingsIntent(context: Context): Intent {
        channel(context)
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
    }

    /** What would stop the reminders from showing (or showing on time), with the page that fixes it. */
    fun problem(context: Context): Pair<String, Intent>? {
        val manager = channel(context)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return "Las notificaciones de Despertar están desactivadas: no verás los avisos." to
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        if ((manager.getNotificationChannel(CHANNEL_ID)?.importance ?: NotificationManager.IMPORTANCE_HIGH) == NotificationManager.IMPORTANCE_NONE) {
            return "Los avisos de objetivos están desactivados en los ajustes del móvil." to channelSettingsIntent(context)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        ) {
            return "Falta el permiso de alarmas exactas: los avisos pueden llegar tarde." to
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        }
        return null
    }

    private fun openIntent(context: Context, requestCode: Int, open: String): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        Intent(context, PlusActivity::class.java)
            .putExtra(PlusActivity.EXTRA_OPEN, open)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    internal fun remind(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        val day = intent.getStringExtra(EXTRA_DAY).orEmpty()
        val goalId = intent.getStringExtra(EXTRA_GOAL).orEmpty()
        val early = intent.getBooleanExtra(EXTRA_EARLY, false)
        val snoozed = intent.getBooleanExtra(EXTRA_SNOOZED, false)
        if (!snoozed) reschedule(context) // the next one
        val goal = get(prefs, day).tasks.firstOrNull { it.id == goalId } ?: return
        if (!prefs.planRemind || goal.done || goal.text.isBlank() || !goal.hasTime || day != dayKey(prefs, 0)) return
        val time = wallTime(prefs, 0, goal)
        val expected = if (early) time - prefs.planLeadMinutes * 60_000L else time
        if (!snoozed && abs(System.currentTimeMillis() - expected) > 10 * 60_000L) return // changed meanwhile
        if (Pomodoro.isFocus(prefs) && prefs.focusGoalId == goal.id) return // already on it
        notifyGoal(context, prefs, day, goal, early)
    }

    private fun notifyGoal(context: Context, prefs: PlusPrefs, day: String, goal: Goal, early: Boolean, test: Boolean = false) {
        val manager = channel(context)
        val minutesLeft = ((wallTime(prefs, 0, goal) - System.currentTimeMillis() + 30_000L) / 60_000L).coerceAtLeast(0)
        val title = if (early && minutesLeft > 0) "En $minutesLeft min: ${goal.text}" else "Ahora: ${goal.text}"
        val text = when {
            test -> "Así te avisaré a la hora de cada objetivo. Si no lo has oído, cambia el sonido en «Sonido de los avisos»."
            early -> "A las ${timeLabel(goal)}. Cierra lo que estés haciendo y prepárate."
            Pomodoro.isFocus(prefs) -> "Lo tenías para las ${timeLabel(goal)}. Cuando acabe este pomodoro, a por ello."
            else -> "Lo tenías para las ${timeLabel(goal)}. Un pomodoro y empiezas con buen pie."
        } + (goal.nextStep?.takeIf { !test }?.let { " Primero: ${it.text}." } ?: "")
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 3_600_000L)
            .setContentIntent(openIntent(context, RC_OPEN, "plan"))
        if (!test && (!Pomodoro.isRunning(prefs) || prefs.focusPhase == Pomodoro.BREAK)) {
            builder.addAction(0, if (early) "Empezar ya" else "Empezar pomodoro", Pomodoro.startIntent(context, goal.text, goal.id, RC_FOCUS))
        }
        if (!test) builder.addAction(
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
        if (prefs.planFullScreen) {
            AlarmLike.show(context, NOTIFICATION_ID, builder, GoalAlertActivity.intent(context, day, goal, test, early = early && minutesLeft > 0), RC_ALERT, canRepeat = !test, quietAtNight = !test)
        } else {
            if (!test && com.sweak.qralarm.plus.routine.NightRoutine.resting(prefs)) builder.setSilent(true)
            try {
                manager.notify(NOTIFICATION_ID, builder.build())
            } catch (_: SecurityException) {
                /* notifications not allowed */
            }
        }
    }

    /** Reminds of [goalId] again in [SNOOZE_MINUTES] minutes. */
    fun snooze(context: Context, day: String, goalId: String) {
        val intent = PendingIntent.getBroadcast(
            context,
            RC_SNOOZE,
            Intent(context, PlanReceiver::class.java)
                .setAction(ACTION_REMIND)
                .putExtra(EXTRA_DAY, day)
                .putExtra(EXTRA_GOAL, goalId)
                .putExtra(EXTRA_SNOOZED, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(context.getSystemService(AlarmManager::class.java), System.currentTimeMillis() + SNOOZE_MINUTES * 60_000L, intent)
        dismissReminder(context)
    }

    /** Shows a sample reminder now, to check that it shows and sounds. */
    fun test(context: Context) {
        val prefs = PlusPrefs(context)
        val now = Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }
        val goal = today(prefs).written.firstOrNull { !it.done }?.copy(
            minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        ) ?: Goal(text = "Tu objetivo", minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE))
        notifyGoal(context, prefs, dayKey(prefs, 0), goal, early = false, test = true)
    }

    // --- Evening review ---------------------------------------------------------------------

    internal fun review(context: Context) {
        val prefs = PlusPrefs(context)
        val today = dayKey(prefs, 0)
        prefs.planReviewDay = today
        reschedule(context)
        if (!prefs.planReview) return
        // The journal, early (not last thing at night): asked here, with the review, until written.
        if (prefs.journalEnabled && !prefs.nightRoutineEnabled && !com.sweak.qralarm.plus.mind.Journal.isDone(prefs, today)) {
            if (prefs.journalSince.isBlank()) prefs.journalSince = today
            val title = "Tu bitácora: 3 líneas"
            val text = "Ahora, antes de que llegue el cansancio: una victoria, qué mejorarías y lo primero de mañana. Dos minutos."
            channel(context)
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setTimeoutAfter(6 * 3_600_000L)
                .setContentIntent(openIntent(context, RC_REVIEW_OPEN, "journal"))
            val screen = ReminderActivity.intent(
                context, ReminderActivity.KIND_JOURNAL, CHANNEL_ID, REVIEW_NOTIFICATION_ID, title, text,
                primary = ReminderActivity.Answer("Escribir 3 líneas", ReminderActivity.open("journal")),
                secondary = ReminderActivity.Answer("Ya la he hecho en papel", ReminderActivity.ACTION_JOURNAL_PAPER),
                close = "Luego"
            )
            AlarmLike.show(context, REVIEW_NOTIFICATION_ID, builder, screen, RC_REVIEW_ALERT)
            return
        }
        val written = today(prefs).written
        val tomorrow = tomorrow(prefs).written
        if (written.isEmpty() && tomorrow.isNotEmpty()) return // nothing to look back on, tomorrow is ready
        val done = written.count { it.done }
        val pending = written.filter { !it.done }
        val pendingExtras = today(prefs).extrasWritten.filter { !it.done }
        val canCarry = pending.isNotEmpty() || pendingExtras.isNotEmpty()
        val title = when {
            written.isEmpty() -> "¿Qué harás mañana?"
            pending.isEmpty() -> "¡Día redondo! ${written.size} de ${written.size} hechos"
            else -> "Repaso del día: $done de ${written.size} hechos"
        }
        val text = buildString {
            if (pending.isNotEmpty()) append("Pendiente: ").append(pending.joinToString(" · ") { it.text }).append(". ")
            if (pendingExtras.isNotEmpty()) append("Extras: ").append(pendingExtras.joinToString(" · ") { it.text }).append(". ")
            append(
                if (tomorrow.isEmpty()) "Apunta los 3 objetivos de mañana, con su hora, y duerme sin darle vueltas."
                else "Mañana ya tienes ${tomorrow.size} objetivo${if (tomorrow.size == 1) "" else "s"}."
            )
        }
        val quote = Quotes.pickIfOn(prefs, Quote.Tag.NIGHT, Quote.Tag.GROWTH, salt = 2)?.let { "\n\n«${it.text}» — ${it.author}" }.orEmpty()
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text + quote))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(6 * 3_600_000L)
            .setContentIntent(openIntent(context, RC_REVIEW_OPEN, PLAN_TOMORROW))
        if (tomorrow.isEmpty()) builder.addAction(0, "Planificar mañana", openIntent(context, RC_REVIEW_OPEN, PLAN_TOMORROW))
        if (canCarry) {
            builder.addAction(
                0,
                "Pasar lo pendiente a mañana",
                PendingIntent.getBroadcast(
                    context,
                    RC_CARRY,
                    Intent(context, PlanReceiver::class.java).setAction(ACTION_CARRY),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        channel(context)
        val screen = ReminderActivity.intent(
            context,
            ReminderActivity.KIND_REVIEW,
            CHANNEL_ID,
            REVIEW_NOTIFICATION_ID,
            title,
            text,
            primary = ReminderActivity.Answer(if (tomorrow.isEmpty()) "Planificar mañana" else "Ver mañana", ReminderActivity.open(PLAN_TOMORROW)),
            secondary = if (canCarry) ReminderActivity.Answer("Pasar lo pendiente a mañana", ReminderActivity.ACTION_CARRY) else null,
            close = "Ahora no"
        )
        AlarmLike.show(context, REVIEW_NOTIFICATION_ID, builder, screen, RC_REVIEW_ALERT)
    }

    /**
     * What today left undone goes to tomorrow, each with its time: goals as goals while there is
     * room (then among the extras) and extras as extras. Returns how many moved.
     */
    fun carryOver(context: Context): Int {
        val prefs = PlusPrefs(context)
        val tomorrow = tomorrow(prefs)
        val carried = carried(today(prefs), tomorrow)
        if (carried !== tomorrow) save(context, carried)
        return carried.tasks.size - tomorrow.tasks.size
    }

    /** [to] with what [from] left undone; the same [to] when there is nothing new to add. */
    internal fun carried(from: DayPlan, to: DayPlan): DayPlan {
        fun fresh(goals: List<Goal>) = goals
            .filter { goal -> !goal.done && to.tasks.none { it.text.equals(goal.text, ignoreCase = true) } }
            .map { it.copy(id = UUID.randomUUID().toString(), missed = true) }
        val goals = fresh(from.written)
        val room = (MAX_GOALS - to.written.size).coerceAtLeast(0)
        val extras = (goals.drop(room) + fresh(from.extrasWritten)).take((MAX_EXTRAS - to.extrasWritten.size).coerceAtLeast(0))
        if (goals.take(room).isEmpty() && extras.isEmpty()) return to
        return to.copy(goals = to.written + goals.take(room), extras = to.extrasWritten + extras)
    }

    internal fun carry(context: Context) {
        val moved = carryOver(context)
        context.getSystemService(NotificationManager::class.java).cancel(REVIEW_NOTIFICATION_ID)
        Toast.makeText(
            context,
            if (moved == 0) "Ya estaba todo en mañana" else "$moved pasado${if (moved == 1) "" else "s"} a mañana",
            Toast.LENGTH_SHORT
        ).show()
    }

    internal fun markDone(context: Context, intent: Intent) {
        setDone(context, intent.getStringExtra(EXTRA_DAY).orEmpty(), intent.getStringExtra(EXTRA_GOAL).orEmpty(), true)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    /** Called when a pomodoro starts: hides the reminder it answers. */
    fun dismissReminder(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    /** Opens the plan on tomorrow's tab (PlusActivity's "open" extra). */
    const val PLAN_TOMORROW = "plan_tomorrow"

    internal const val REMIND = ACTION_REMIND
    internal const val DONE = ACTION_DONE
    internal const val REVIEW = ACTION_REVIEW
    internal const val CARRY = ACTION_CARRY
}

class PlanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmLike.silence(context) // answered from the notification (or a new reminder, which rings anew)
        when (intent.action) {
            DayPlans.REMIND -> DayPlans.remind(context, intent)
            DayPlans.DONE -> DayPlans.markDone(context, intent)
            DayPlans.REVIEW -> DayPlans.review(context)
            DayPlans.CARRY -> DayPlans.carry(context)
        }
    }
}
