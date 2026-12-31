package com.sweak.qralarm.plus.focus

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
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.stats.FocusEntry
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.ui.PlusActivity

/**
 * Pomodoro: a focus time that blocks the distracting apps, then a short break (a long one after
 * the last pomodoro of a cycle). Times follow the trusted clock, so setting the clock forward does
 * not end a pomodoro early; giving one up can require the unlock code.
 */
object Pomodoro {

    const val IDLE = "idle"
    const val FOCUS = "focus"
    const val BREAK = "break"

    const val BLOCK_NONE = "none"
    const val BLOCK_APPS = "apps"
    const val BLOCK_ALL = "all"

    /** The trigger of the block a running pomodoro puts in force. */
    const val TRIGGER = "pomodoro"

    const val ACTION_PHASE_END = "com.sweak.qralarm.plus.POMODORO_END"
    const val ACTION_START = "com.sweak.qralarm.plus.POMODORO_START"
    const val EXTRA_TASK = "task"
    const val EXTRA_GOAL = "goal"

    private const val CHANNEL_RUNNING = "despertar_focus_running"
    private const val CHANNEL_DONE = "despertar_focus_done"
    private const val NOTIFICATION_RUNNING = 7_960
    private const val NOTIFICATION_DONE = 7_961
    private const val RC_END = 7_962
    private const val RC_OPEN = 7_963
    private const val RC_START = 7_964
    private const val RC_ALERT = 7_965

    /** A pomodoro started this soon after the last one (or its break) ended continues the cycle. */
    private const val CYCLE_GAP_MS = 45 * 60_000L

    fun isRunning(prefs: PlusPrefs) = prefs.focusPhase != IDLE

    fun isFocus(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) =
        prefs.focusPhase == FOCUS && now + prefs.clockOffset < prefs.focusPhaseEndsAt

    /** True while the running break is the long one, after the last pomodoro of the cycle. */
    fun isLongBreak(prefs: PlusPrefs) = prefs.focusPhase == BREAK && prefs.focusRound >= prefs.focusRoundsBeforeLong

    fun remainingMs(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Long =
        (prefs.focusPhaseEndsAt - (now + prefs.clockOffset)).coerceAtLeast(0)

    fun phaseLengthMs(prefs: PlusPrefs): Long = (prefs.focusPhaseEndsAt - prefs.focusPhaseStartedAt).coerceAtLeast(1)

    /** The block of the pomodoro in focus, or null (during breaks, or when it blocks nothing). */
    fun period(prefs: PlusPrefs, now: Long): BlockPeriod? {
        if (!isFocus(prefs, now)) return null
        val mode = prefs.focusBlockMode
        if (mode == BLOCK_NONE) return null
        val packages = if (mode == BLOCK_ALL) emptySet() else prefs.focusPackages
        if (mode == BLOCK_APPS && packages.isEmpty()) return null
        val schedule = BlockSchedule(
            id = TRIGGER,
            name = "Pomodoro",
            trigger = TRIGGER,
            blockAll = mode == BLOCK_ALL,
            packages = packages
        )
        return BlockPeriod(schedule, prefs.focusPhaseStartedAt, prefs.focusPhaseEndsAt)
    }

    /** Starts a pomodoro (or the next one, skipping the rest of a break). */
    fun start(context: Context, task: String, goalId: String = "") {
        val prefs = PlusPrefs(context)
        if (isFocus(prefs)) return
        val trusted = prefs.trustedNow()
        val rounds = prefs.focusRoundsBeforeLong
        val continues = prefs.focusLastEndAt > 0 && trusted - prefs.focusLastEndAt in 0..CYCLE_GAP_MS
        prefs.focusRound = if (continues && prefs.focusRound in 1 until rounds) prefs.focusRound + 1 else 1
        prefs.focusTask = task.trim()
        prefs.focusGoalId = goalId
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_DONE)
        if (goalId.isNotBlank()) com.sweak.qralarm.plus.plan.DayPlans.dismissReminder(context)
        enter(context, prefs, FOCUS, prefs.focusMinutes)
        // Into the focus screen: the plant, the time, nothing else.
        FocusActivity.launch(context)
        // On the main thread: the guard reads the screen. It closes a blocked app already open.
        android.os.Handler(android.os.Looper.getMainLooper()).post { GuardService.instance?.enforceBlockOnForeground() }
    }

    /** Gives up the pomodoro in focus: it is logged as not finished and the cycle starts over. */
    fun abandon(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.focusPhase != FOCUS) return
        val trusted = prefs.trustedNow()
        val minutes = ((trusted - prefs.focusPhaseStartedAt) / 60_000L).toInt().coerceAtLeast(0)
        FocusLog.add(prefs, FocusEntry(FocusLog.dayKey(trusted), trusted, minutes, prefs.focusTask, prefs.focusGoalId, done = false))
        prefs.focusLastEndAt = 0
        prefs.focusRound = 0
        stop(context, prefs)
    }

    /**
     * «Ya está, cuéntala»: the focus ends now and counts as a flower, for the minutes really done
     * (marked as counted by hand). Then the break, as if the time had run out.
     */
    fun finishNow(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.focusPhase != FOCUS) return
        prefs.focusManualNext = true
        prefs.focusPhaseEndsAt = prefs.trustedNow()
        onPhaseEnd(context)
    }

    /** Focused without the timer: a flower for [minutes] on [task], counted by hand. */
    fun logManual(context: Context, minutes: Int, task: String) {
        val prefs = PlusPrefs(context)
        val now = prefs.trustedNow()
        FocusLog.add(prefs, FocusEntry(FocusLog.dayKey(now), now, minutes.coerceIn(5, 240), task.trim(), "", done = true, manual = true))
        prefs.focusPlants = maxOf(prefs.focusPlants, FocusLog.load(prefs).count { it.done } - 1) + 1
        com.sweak.qralarm.plus.mind.Soundscape.bowl()
    }

    /** Ends a break now, without starting another pomodoro. */
    fun endBreak(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.focusPhase != BREAK) return
        prefs.focusLastEndAt = prefs.trustedNow()
        stop(context, prefs)
    }

    /** The phase is over if its time has passed (the alarm may be late, or the phone was off). */
    fun checkDue(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.focusPhase != IDLE && prefs.trustedNow() >= prefs.focusPhaseEndsAt) onPhaseEnd(context)
    }

    /** After a reboot or an update: the alarm is gone, so set it again (or end the phase). */
    fun restore(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.focusPhase == IDLE) return
        if (prefs.trustedNow() >= prefs.focusPhaseEndsAt) {
            onPhaseEnd(context)
        } else {
            setAlarm(context, prefs)
            showRunning(context, prefs)
        }
    }

    internal fun onPhaseEnd(context: Context) {
        val prefs = PlusPrefs(context)
        val now = prefs.trustedNow()
        when (prefs.focusPhase) {
            FOCUS -> {
                if (now < prefs.focusPhaseEndsAt - 1_000) return setAlarm(context, prefs) // early: the clock moved
                val end = prefs.focusPhaseEndsAt
                val minutes = ((end - prefs.focusPhaseStartedAt) / 60_000L).toInt()
                val manual = prefs.focusManualNext.also { prefs.focusManualNext = false }
                FocusLog.add(prefs, FocusEntry(FocusLog.dayKey(end), end, minutes, prefs.focusTask, prefs.focusGoalId, manual = manual))
                prefs.focusPlants = maxOf(prefs.focusPlants, FocusLog.load(prefs).count { it.done } - 1) + 1
                prefs.focusLastEndAt = end
                val long = prefs.focusRound >= prefs.focusRoundsBeforeLong
                val rest = if (long) prefs.longBreakMinutes else prefs.shortBreakMinutes
                val today = FocusLog.doneOn(FocusLog.load(prefs), FocusLog.dayKey(end)).size
                val goal = prefs.focusDailyGoal
                val tally = if (goal > 0) "Tu jardín: $today de $goal flores hoy." else "Llevas $today flores hoy."
                if (rest > 0) {
                    enter(context, prefs, BREAK, rest)
                    notifyDone(
                        context,
                        "¡Tu planta ha florecido! Descanso de $rest min",
                        "$tally " + if (long) "Has cerrado el ciclo: sal a caminar o estírate." else "Levántate, bebe agua y mira lejos.",
                        startAgain = false,
                        canFinish = isTaskOpen(prefs)
                    )
                } else {
                    stop(context, prefs)
                    notifyDone(context, "¡Tu planta ha florecido!", tally, startAgain = true, canFinish = isTaskOpen(prefs))
                }
            }
            BREAK -> {
                if (now < prefs.focusPhaseEndsAt - 1_000) return setAlarm(context, prefs)
                val wasLong = isLongBreak(prefs)
                prefs.focusLastEndAt = prefs.focusPhaseEndsAt
                if (prefs.focusAutoContinue && !wasLong) {
                    prefs.focusPhase = IDLE
                    start(context, prefs.focusTask, prefs.focusGoalId)
                    notifyDone(context, "A por el siguiente", taskLine(prefs) ?: "Pomodoro de ${prefs.focusMinutes} min en marcha.", startAgain = false)
                } else {
                    stop(context, prefs)
                    notifyDone(
                        context,
                        "Descanso terminado",
                        if (wasLong) "¿Empiezas otro ciclo?" else "¿Plantamos otra?" + (taskLine(prefs)?.let { " $it" } ?: ""),
                        startAgain = true
                    )
                }
            }
        }
    }

    /** The goal this focus was for ("week:<monday>:<index>" for a goal of the week). */
    private fun weekRef(id: String): Pair<String, Int>? =
        id.takeIf { it.startsWith("week:") }?.split(":")?.takeIf { it.size == 3 }?.let { it[1] to (it[2].toIntOrNull() ?: return null) }

    /** What the focus is for, when it is something of today's plan (with its steps). */
    fun task(prefs: PlusPrefs): com.sweak.qralarm.plus.plan.Goal? = prefs.focusGoalId.takeIf { it.isNotBlank() }?.let { id ->
        com.sweak.qralarm.plus.plan.DayPlans.today(prefs).tasks.firstOrNull { it.id == id }
    }

    /** Ticks a step of what the focus is for; the last one finishes it, with its celebration. */
    fun tickStep(context: Context, stepId: String, done: Boolean) {
        val prefs = PlusPrefs(context)
        val goal = task(prefs) ?: return
        val plans = com.sweak.qralarm.plus.plan.DayPlans
        val plan = plans.today(prefs)
        if (!plans.setStep(context, plan.day, goal.id, stepId, done)) return
        val celebrate = com.sweak.qralarm.plus.mind.CelebrateActivity
        if (plan.isExtra(goal.id)) celebrate.extraDone(context, goal.text) else celebrate.goalDone(context, plan.day, goal.text)
        prefs.focusGoalId = ""
    }

    /** The step the focus is on is another one now: its notification says so. */
    internal fun stepChanged(context: Context) {
        val prefs = PlusPrefs(context)
        if (isFocus(prefs)) showRunning(context, prefs)
    }

    /** The focus was for something on today's plan or this week's goals that is not done yet. */
    fun isTaskOpen(prefs: PlusPrefs): Boolean {
        val id = prefs.focusGoalId
        if (id.isBlank()) return false
        weekRef(id)?.let { (week, i) ->
            return com.sweak.qralarm.plus.stats.WeeklyReview.all(prefs).firstOrNull { it.week == week }?.goals?.getOrNull(i)?.done == false
        }
        val plan = com.sweak.qralarm.plus.plan.DayPlans.today(prefs)
        return (plan.goals + plan.extras).any { it.id == id && !it.done }
    }

    /** "¡Lo he terminado!": ticks what the focus was for, and celebrates it. */
    fun markTaskDone(context: Context) {
        val prefs = PlusPrefs(context)
        val id = prefs.focusGoalId
        if (!isTaskOpen(prefs)) return
        val celebrate = com.sweak.qralarm.plus.mind.CelebrateActivity
        weekRef(id)?.let { (week, i) ->
            val review = com.sweak.qralarm.plus.stats.WeeklyReview
            review.toggleGoal(prefs, week, i)
            val after = review.all(prefs).firstOrNull { it.week == week }
            celebrate.launch(
                context,
                if (after?.allDone == true) celebrate.KIND_WEEK_ALL else celebrate.KIND_WEEK_GOAL,
                prefs.focusTask
            )
            prefs.focusGoalId = ""
            return
        }
        val plans = com.sweak.qralarm.plus.plan.DayPlans
        val plan = plans.today(prefs)
        plans.setDone(context, plan.day, id, true)
        if (plan.goals.any { it.id == id }) celebrate.goalDone(context, plan.day, prefs.focusTask)
        else celebrate.extraDone(context, prefs.focusTask)
        prefs.focusGoalId = ""
    }

    private fun taskLine(prefs: PlusPrefs) = prefs.focusTask.takeIf { it.isNotBlank() }?.let { "«$it»" + (task(prefs)?.nextStepLine?.let { step -> " · $step" } ?: "") }

    private fun enter(context: Context, prefs: PlusPrefs, phase: String, minutes: Int) {
        val trusted = prefs.trustedNow()
        prefs.focusPhaseStartedAt = trusted
        prefs.focusPhaseEndsAt = trusted + minutes * 60_000L
        prefs.focusPhase = phase
        setAlarm(context, prefs)
        showRunning(context, prefs)
        // Rain, piano, flute… while the plant grows; quiet in the break.
        if (phase == FOCUS) {
            val ambient = com.sweak.qralarm.plus.mind.Soundscape.Ambient.entries.getOrElse(prefs.focusAmbient) { com.sweak.qralarm.plus.mind.Soundscape.Ambient.NONE }
            com.sweak.qralarm.plus.mind.Soundscape.startAmbient(context, ambient, prefs.practiceSong)
        } else {
            com.sweak.qralarm.plus.mind.Soundscape.stopAmbient()
        }
    }

    private fun stop(context: Context, prefs: PlusPrefs) {
        com.sweak.qralarm.plus.mind.Soundscape.stopAmbient()
        prefs.focusPhase = IDLE
        context.getSystemService(AlarmManager::class.java).cancel(endIntent(context))
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_RUNNING)
    }

    private fun endIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        RC_END,
        Intent(context, PomodoroReceiver::class.java).setAction(ACTION_PHASE_END),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun setAlarm(context: Context, prefs: PlusPrefs) {
        val at = prefs.focusPhaseEndsAt - prefs.clockOffset // back to the phone's clock
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, endIntent(context))
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, endIntent(context))
        }
    }

    private fun openIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        RC_OPEN,
        // While it runs, the notification opens the focus screen itself.
        (if (PlusPrefs(context).focusPhase != IDLE) Intent(context, FocusActivity::class.java)
        else Intent(context, PlusActivity::class.java).putExtra(PlusActivity.EXTRA_OPEN, "focus"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** "Empezar otro" from a notification: a pomodoro on the same task. */
    fun startIntent(context: Context, task: String, goalId: String, requestCode: Int = RC_START): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, PomodoroReceiver::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_TASK, task)
                .putExtra(EXTRA_GOAL, goalId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    internal fun channels(context: Context): NotificationManager {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_RUNNING) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_RUNNING, "Pomodoro en marcha", NotificationManager.IMPORTANCE_LOW)
            )
        }
        if (manager.getNotificationChannel(CHANNEL_DONE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_DONE, "Fin de pomodoro y descanso", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        return manager
    }

    /** The countdown in the notification shade. */
    private fun showRunning(context: Context, prefs: PlusPrefs) {
        val focus = prefs.focusPhase == FOCUS
        val title = if (focus) {
            "Pomodoro ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}"
        } else {
            if (isLongBreak(prefs)) "Descanso largo" else "Descanso"
        }
        val text = if (focus) taskLine(prefs) ?: "Tu planta crece: el móvil puede esperar." else "Despéjate: luego, otro pomodoro."
        try {
            channels(context).notify(
                NOTIFICATION_RUNNING,
                NotificationCompat.Builder(context, CHANNEL_RUNNING)
                    .setSmallIcon(R.drawable.ic_qralarm)
                    .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setOngoing(true)
                    .setSilent(true)
                    .setShowWhen(true)
                    .setWhen(prefs.focusPhaseEndsAt - prefs.clockOffset)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                    .setContentIntent(openIntent(context))
                    .build()
            )
        } catch (_: SecurityException) {
            /* notifications not allowed: the screen still shows the time */
        }
    }

    private fun notifyDone(context: Context, title: String, text: String, startAgain: Boolean, canFinish: Boolean = false) {
        val prefs = PlusPrefs(context)
        // Watching the pomodoro screen (and it carries on there, into the break): a bowl is enough.
        if (FocusActivity.visible && prefs.focusPhase != IDLE) {
            com.sweak.qralarm.plus.mind.Soundscape.bowl()
            return
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(30 * 60_000L)
            .setContentIntent(openIntent(context))
        if (startAgain) {
            builder.addAction(0, "Plantar otra", startIntent(context, prefs.focusTask, prefs.focusGoalId))
        }
        channels(context)
        val screen = ReminderActivity.intent(
            context,
            ReminderActivity.KIND_FOCUS,
            CHANNEL_DONE,
            NOTIFICATION_DONE,
            title,
            text,
            primary = when {
                canFinish -> ReminderActivity.Answer("¡Lo he terminado!", ReminderActivity.ACTION_FOCUS_DONE)
                startAgain -> ReminderActivity.Answer("Plantar otra", ReminderActivity.ACTION_FOCUS)
                else -> null
            },
            secondary = when {
                canFinish && startAgain -> ReminderActivity.Answer("Plantar otra", ReminderActivity.ACTION_FOCUS)
                startAgain -> null
                else -> ReminderActivity.Answer("Ver mi jardín", ReminderActivity.open("focus"))
            },
            close = if (startAgain) "Ahora no" else "Vale"
        )
        // Rings once: a pomodoro's end never comes back again and again like a missed alarm.
        AlarmLike.show(context, NOTIFICATION_DONE, builder, screen, RC_ALERT, canRepeat = false, quietAtNight = false)
    }
}

class PomodoroReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmLike.silence(context) // answered from the notification (or a new reminder, which rings anew)
        when (intent.action) {
            Pomodoro.ACTION_PHASE_END -> Pomodoro.onPhaseEnd(context)
            Pomodoro.ACTION_START -> Pomodoro.start(
                context,
                intent.getStringExtra(Pomodoro.EXTRA_TASK).orEmpty(),
                intent.getStringExtra(Pomodoro.EXTRA_GOAL).orEmpty()
            )
        }
    }
}
