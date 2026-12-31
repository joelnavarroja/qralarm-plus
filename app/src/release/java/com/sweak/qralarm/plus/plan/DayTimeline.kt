package com.sweak.qralarm.plus.plan

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.BlockSchedule
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.stats.WakeLog
import java.util.Calendar

enum class TimelineKind { ALARM, MORNING_ROUTINE, GOAL, FOCUS, BLOCK, REVIEW, NIGHT_ROUTINE, BEDTIME }

/**
 * One moment of the day. Times are trusted millis (the clock the app keeps, not the one a
 * changed phone clock shows).
 */
class TimelineItem(
    val kind: TimelineKind,
    val start: Long,
    val end: Long? = null,
    val title: String,
    val detail: String = "",
    /** Something to do: done or not. Null for what just happens (an alarm, a block). */
    val done: Boolean? = null,
    val goal: Goal? = null,
    /** An «if there is time»: it does not count for winning the day. */
    val extra: Boolean = false
) {
    fun isNow(now: Long) = start <= now && (end ?: start) > now
}

/**
 * The day in one line, like a planner's timeline: the alarm, the routines, the goals with a time,
 * the pomodoros, the blocks, the evening review and bedtime. Built only from what the app already
 * keeps: nothing to enter twice.
 */
object DayTimeline {

    /** Pomodoros closer than this, on the same thing, are shown as one stretch. */
    private const val MERGE_GAP_MS = 15 * 60_000L
    private const val HOUR = 3_600_000L

    /** Midnight starting the day [offset] days from today (trusted millis). */
    fun dayStart(prefs: PlusPrefs, offset: Int): Long = Calendar.getInstance().apply {
        timeInMillis = prefs.trustedNow()
        add(Calendar.DAY_OF_YEAR, offset)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun at(dayStart: Long, minuteOfDay: Int): Long = Calendar.getInstance().apply {
        timeInMillis = dayStart
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        set(Calendar.MINUTE, minuteOfDay % 60)
    }.timeInMillis

    /** [plan]: the day's goals as being edited, when newer than the saved ones. */
    fun build(prefs: PlusPrefs, offset: Int, plan: DayPlan? = null): List<TimelineItem> {
        val off = prefs.clockOffset
        val now = prefs.trustedNow()
        val start = dayStart(prefs, offset)
        val end = dayStart(prefs, offset + 1)
        val day = DayPlans.dayKey(prefs, offset)
        val isToday = offset == 0
        fun inDay(t: Long) = t in start until end
        val items = mutableListOf<TimelineItem>()

        // Waking up: what happened, or the alarm still to ring.
        val morning = WakeLog.load(prefs).lastOrNull { inDay(it.ringAt + off) }
        val nextAlarm = prefs.nextAlarmMillis.takeIf { it > 0 }?.plus(off)
        if (morning != null) {
            items += TimelineItem(
                TimelineKind.ALARM,
                morning.ringAt + off,
                title = "Despertador",
                detail = morning.secondsToGetUp?.let { "En pie en ${WakeLog.timeLabel(it)}" } ?: "Sin escanear todavía",
                done = morning.isUp
            )
            if (prefs.routineEnabled || morning.routineDone) {
                items += TimelineItem(
                    TimelineKind.MORNING_ROUTINE,
                    (morning.dismissedAt.takeIf { it > 0 } ?: morning.ringAt) + off,
                    title = "Rutina de mañana",
                    detail = if (morning.routineDone) "Completada" else "Sin terminar",
                    done = morning.routineDone
                )
            }
        } else if (nextAlarm != null && inDay(nextAlarm) && nextAlarm > now) {
            items += TimelineItem(TimelineKind.ALARM, nextAlarm, title = "Despertador", detail = "Sonará con tu código")
            val morningAlarm = Calendar.getInstance().apply { timeInMillis = nextAlarm }.get(Calendar.HOUR_OF_DAY) < 12
            if (prefs.routineEnabled && morningAlarm) {
                items += TimelineItem(
                    TimelineKind.MORNING_ROUTINE,
                    nextAlarm + 60_000L,
                    title = "Rutina de mañana",
                    detail = "Al escanear el código"
                )
            }
        }

        // The goals and extras with a time.
        val log = FocusLog.load(prefs)
        val shown = plan ?: DayPlans.get(prefs, day)
        shown.tasks.filter { it.hasTime }.forEach { goal ->
            val extra = shown.isExtra(goal.id)
            val t = at(start, goal.minute)
            val pomodoros = FocusLog.countForGoal(log, goal.id)
            items += TimelineItem(
                TimelineKind.GOAL,
                t,
                title = goal.text,
                detail = when {
                    goal.done && pomodoros > 0 -> "Hecho · ${pomodoroCount(pomodoros)}"
                    goal.done -> "Hecho"
                    isToday && t < now -> "Pendiente" + if (pomodoros > 0) " · ${pomodoroCount(pomodoros)}" else ""
                    pomodoros > 0 -> pomodoroCount(pomodoros)
                    prefs.planRemind -> "Te avisará a esta hora"
                    extra -> "Si te da tiempo"
                    else -> "Objetivo del día"
                }.let { if (extra && it != "Si te da tiempo") "Extra · $it" else it } +
                    if (!goal.done && goal.steps.isNotEmpty()) " · ${goal.steps.count { it.done }} de ${goal.steps.size} pasos" else "",
                done = goal.done,
                goal = goal,
                extra = extra
            )
        }

        // The pomodoros done, in stretches; and the one running now.
        val stretches = mutableListOf<Triple<Long, Long, MutableList<com.sweak.qralarm.plus.stats.FocusEntry>>>()
        log.filter { it.day == day }.sortedBy { it.at }.forEach { entry ->
            val from = entry.at - entry.minutes * 60_000L
            val last = stretches.lastOrNull()
            if (last != null && from - last.second <= MERGE_GAP_MS && last.third.last().task == entry.task) {
                last.third += entry
                stretches[stretches.lastIndex] = Triple(last.first, entry.at, last.third)
            } else {
                stretches += Triple(from, entry.at, mutableListOf(entry))
            }
        }
        stretches.forEach { (from, to, entries) ->
            val done = entries.count { it.done }
            val minutes = entries.sumOf { it.minutes }
            items += TimelineItem(
                TimelineKind.FOCUS,
                from,
                to,
                title = entries.first().task.ifBlank { "Pomodoro" },
                detail = buildString {
                    append(if (done == 0) "Abandonado" else pomodoroCount(done))
                    append(" · $minutes min")
                },
                done = done > 0
            )
        }
        if (isToday && Pomodoro.isFocus(prefs)) {
            items += TimelineItem(
                TimelineKind.FOCUS,
                prefs.focusPhaseStartedAt,
                prefs.focusPhaseEndsAt,
                title = prefs.focusTask.ifBlank { "Pomodoro" },
                detail = "En marcha · ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}"
            )
        }

        // Blocks by hours that start this day.
        if (prefs.blockEnabled) {
            val dayIndex = BlockSchedule.dayIndex(Calendar.getInstance().apply { timeInMillis = start })
            prefs.blockSchedules
                .filter { it.enabled && it.trigger == com.sweak.qralarm.plus.focus.BlockSchedule.HOURS && it.hasDay(dayIndex) && it.startMinute != it.endMinute }
                .forEach { s ->
                    val from = at(start, s.startMinute)
                    val to = if (s.endMinute > s.startMinute) at(start, s.endMinute) else at(end, s.endMinute)
                    items += TimelineItem(
                        TimelineKind.BLOCK,
                        from,
                        to,
                        title = s.name,
                        detail = if (s.blockAll) "Bloqueo: todo el móvil" else when (val n = s.packages.size) {
                            1 -> "Bloqueo: 1 app"
                            else -> "Bloqueo: $n apps"
                        }
                    )
                }
        }

        // The evening: review, night routine, bed.
        if (prefs.planReview) {
            items += TimelineItem(
                TimelineKind.REVIEW,
                at(start, prefs.planReviewMinute),
                title = "Repaso del día",
                detail = "Cómo ha ido y qué harás mañana"
            )
        }
        if (prefs.nightRoutineEnabled) {
            val planned = prefs.nightScheduledAt.takeIf { it > 0 }?.plus(off)
            val done = day in prefs.nightDoneDays
            if (planned != null && inDay(planned) || done) {
                items += TimelineItem(
                    TimelineKind.NIGHT_ROUTINE,
                    planned?.takeIf { inDay(it) } ?: at(start, 22 * 60),
                    title = "Rutina de noche",
                    detail = if (done) "Completada" else "Antes de acostarte",
                    done = if (done) true else null
                )
            }
        }
        if (prefs.bedtimeEnabled) {
            // The bedtime of this day's night: from noon until early next morning.
            val noon = at(start, 12 * 60)
            val bed = Bedtime.nextBedtime(prefs, prefs.nextAlarmMillis, after = noon - off).takeIf { it > 0 }?.plus(off)
            if (bed != null && bed in noon until end + 6 * HOUR) {
                val sleep = Bedtime.sleepUntilAlarm(prefs, bed - off, prefs.nextAlarmMillis)
                items += TimelineItem(
                    TimelineKind.BEDTIME,
                    bed,
                    title = "A la cama",
                    detail = sleep?.let { "Dormir ${Bedtime.sleepLabel(it)}" } ?: "Sin móvil"
                )
            }
        }

        return items.sortedWith(compareBy({ it.start }, { it.kind.ordinal }))
    }

    /**
     * What comes next today, for the home card (a running pomodoro already has its own line
     * there, and a block is not something to do).
     */
    fun next(prefs: PlusPrefs): TimelineItem? {
        val now = prefs.trustedNow()
        return build(prefs, 0).firstOrNull { it.start > now && it.done != true && it.kind != TimelineKind.BLOCK }
    }

    private fun pomodoroCount(n: Int) = if (n == 1) "1 pomodoro" else "$n pomodoros"
}
