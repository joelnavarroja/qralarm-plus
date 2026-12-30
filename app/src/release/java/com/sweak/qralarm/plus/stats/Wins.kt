package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import java.util.Calendar

/** The small wins a day can have; each one is counted only on days it applies. */
enum class WinKind(val title: String) {
    WAKE("En pie"),
    MORNING_ROUTINE("Rutina de mañana"),
    GOALS("Objetivos del día"),
    FOCUS("Jardín del pomodoro"),
    WORD("Palabra dada"),
    NIGHT_ROUTINE("Rutina de noche"),
    JOURNAL("Bitácora")
}

/** One win on one day: whether it counts, whether it is done, and a short line on how it went. */
class Win(
    val kind: WinKind,
    val applies: Boolean,
    val done: Boolean,
    val detail: String,
    /** Of how many things it is made, and how many are done. */
    val parts: Int = 1,
    val partsDone: Int = 0,
    private val marked: Boolean = false
) {
    /** One single thing missing out of several: not all or nothing, it can count as «casi». */
    val canBeAlmost: Boolean get() = applies && !done && parts >= 2 && parts - partsDone == 1

    /** Marked as «casi»: worth half a win. Finishing it, or missing more, leaves it behind. */
    val almost: Boolean get() = canBeAlmost && marked
}

class DayWins(val day: String, val wins: List<Win>) {
    val possible: Int get() = wins.count { it.applies }
    val achieved: Int get() = wins.count { it.applies && it.done }
    val almost: Int get() = wins.count { it.almost }

    /** In half wins: a whole one is two, a «casi» is one. */
    private val halves: Int get() = achieved * 2 + almost

    /** A day "won": more than half of the wins that applied that day. */
    val won: Boolean get() = possible > 0 && halves > possible

    /** Whole wins still needed to win the day. */
    val needed: Int get() = if (won) 0 else (possible + 2 - halves) / 2
}

/**
 * The day's wins, from what the app already logs: the mornings, the routines, the plan and the
 * pomodoros. Nothing to fill in by hand: doing the things is what counts.
 */
object Wins {

    private const val KEEP_DAYS = 400

    /** The night routine was finished: it counts for the evening it started (after midnight too). */
    fun onNightRoutineDone(prefs: PlusPrefs) {
        val started = prefs.routineStartedAt.takeIf { it > 0 } ?: System.currentTimeMillis()
        val day = FocusLog.dayKey(started + prefs.clockOffset - 6 * 3_600_000L)
        val cutoff = DayPlans.dayKey(prefs, -KEEP_DAYS)
        prefs.nightDoneDays = (prefs.nightDoneDays + day).filter { it >= cutoff }.toSet()
        prefs.nightDoneAt = System.currentTimeMillis()
        // The journal is written in the night routine: finishing it keeps that word too.
        val journal = com.sweak.qralarm.plus.mind.Journal
        if (prefs.journalEnabled && !journal.isDone(prefs, day)) {
            journal.save(prefs, com.sweak.qralarm.plus.mind.JournalEntry(day = day, routine = true))
        }
    }

    /** Marks (or not) a win of [day] with one single thing missing as «casi». */
    fun setAlmost(prefs: PlusPrefs, day: String, kind: WinKind, on: Boolean) {
        val cutoff = DayPlans.dayKey(prefs, -KEEP_DAYS)
        val kept = prefs.almostWins.filter { it.substringBefore('/') >= cutoff }.toSet()
        prefs.almostWins = if (on) kept + "$day/${kind.name}" else kept - "$day/${kind.name}"
    }

    /** A routine stopped with only its last step to go: «casi», not nothing. */
    fun onRoutineAlmost(prefs: PlusPrefs, night: Boolean) {
        if (!night) return setAlmost(prefs, DayPlans.dayKey(prefs, 0), WinKind.MORNING_ROUTINE, true)
        val started = prefs.routineStartedAt.takeIf { it > 0 } ?: System.currentTimeMillis()
        setAlmost(prefs, FocusLog.dayKey(started + prefs.clockOffset - 6 * 3_600_000L), WinKind.NIGHT_ROUTINE, true)
    }

    /** The first day the night routine was logged. */
    private fun since(prefs: PlusPrefs): String =
        prefs.winsSince.ifBlank { DayPlans.dayKey(prefs, 0).also { prefs.winsSince = it } }

    private fun dayStart(day: String): Long? = try {
        val (y, m, d) = day.split('-').map { it.toInt() }
        Calendar.getInstance().apply {
            clear()
            set(y, m - 1, d, 0, 0, 0)
        }.timeInMillis
    } catch (_: Throwable) {
        null
    }

    /** Everything the wins are read from, loaded once for many days. */
    private class Logs(prefs: PlusPrefs) {
        val mornings = WakeLog.load(prefs)
        val plans = DayPlans.loadAll(prefs).associateBy { it.day }
        val focus = FocusLog.load(prefs)
    }

    fun forDay(prefs: PlusPrefs, day: String): DayWins = forDay(prefs, day, DayPlans.dayKey(prefs, 0), Logs(prefs))

    private fun forDay(prefs: PlusPrefs, day: String, today: String, logs: Logs): DayWins {
        val isToday = day == today
        val almost = prefs.almostWins
        fun marked(kind: WinKind) = "$day/${kind.name}" in almost
        // A routine only knows it was one step short when it was stopped there.
        fun routineParts(kind: WinKind) = if (marked(kind)) 2 else 1
        val start = dayStart(day) ?: 0L
        val morning = logs.mornings.lastOrNull { it.ringAt + prefs.clockOffset in start until start + 86_400_000L }
        val plan = logs.plans[day]?.written.orEmpty()
        val log = logs.focus
        val pomodoros = FocusLog.doneOn(log, day).size
        val triedFocus = log.any { it.day == day }
        val goal = prefs.focusDailyGoal

        val wake = Win(
            WinKind.WAKE,
            applies = morning != null,
            done = morning?.isUp == true,
            detail = when {
                morning == null -> if (isToday) "Sin alarma hoy" else "Sin alarma"
                morning.isUp -> "En pie en ${WakeLog.timeLabel(morning.secondsToGetUp ?: 0)}"
                else -> "Aún por escanear"
            }
        )
        val routine = Win(
            WinKind.MORNING_ROUTINE,
            applies = morning != null && (prefs.routineEnabled || morning.routineDone),
            done = morning?.routineDone == true,
            detail = when {
                morning?.routineDone == true -> "Completada"
                !prefs.routineEnabled -> "Desactivada"
                morning == null -> "Empieza al apagar la alarma"
                marked(WinKind.MORNING_ROUTINE) -> "Te faltó el último paso"
                else -> "Sin terminar"
            },
            parts = routineParts(WinKind.MORNING_ROUTINE),
            partsDone = routineParts(WinKind.MORNING_ROUTINE) - 1,
            marked = marked(WinKind.MORNING_ROUTINE)
        )
        val goals = Win(
            WinKind.GOALS,
            applies = plan.isNotEmpty(),
            done = plan.isNotEmpty() && plan.all { it.done },
            detail = if (plan.isEmpty()) (if (isToday) "Sin plan: escribe tus 3 objetivos" else "Sin plan")
            else "${plan.count { it.done }} de ${plan.size} hechos",
            parts = plan.size,
            partsDone = plan.count { it.done },
            marked = marked(WinKind.GOALS)
        )
        val focus = Win(
            WinKind.FOCUS,
            applies = goal > 0 && (triedFocus || (isToday && log.isNotEmpty())),
            done = goal > 0 && pomodoros >= goal,
            detail = if (pomodoros == 0 && !triedFocus) "Ninguna flor todavía" else "$pomodoros de $goal flores",
            parts = goal,
            partsDone = pomodoros,
            marked = marked(WinKind.FOCUS)
        )
        val words = com.sweak.qralarm.plus.mind.Word.items(prefs).filter { !it.weekly }
        val wordsSince = prefs.wordWinsSince.ifBlank { today.also { prefs.wordWinsSince = it } }
        val wordsDone = words.count { "$day/${it.id}" in prefs.wordDone }
        val word = Win(
            WinKind.WORD,
            applies = words.isNotEmpty() && day >= wordsSince,
            done = words.isNotEmpty() && wordsDone == words.size,
            detail = if (words.isEmpty()) "Sin compromisos diarios" else "$wordsDone de ${words.size} cumplidos",
            parts = words.size,
            partsDone = wordsDone,
            marked = marked(WinKind.WORD)
        )
        val nightDone = day in prefs.nightDoneDays
        val night = Win(
            WinKind.NIGHT_ROUTINE,
            // Finished night routines are logged since this version: older days do not count as missed.
            applies = (prefs.nightRoutineEnabled && day >= since(prefs)) || nightDone,
            done = nightDone,
            detail = when {
                nightDone -> "Completada"
                !prefs.nightRoutineEnabled -> "Desactivada"
                marked(WinKind.NIGHT_ROUTINE) -> "Te faltó el último paso"
                isToday -> "Esta noche"
                else -> "No se hizo"
            },
            parts = routineParts(WinKind.NIGHT_ROUTINE),
            partsDone = routineParts(WinKind.NIGHT_ROUTINE) - 1,
            marked = marked(WinKind.NIGHT_ROUTINE)
        )
        val journalSince = prefs.journalSince
        val written = com.sweak.qralarm.plus.mind.Journal.isDone(prefs, day)
        val journal = Win(
            WinKind.JOURNAL,
            // Counted from the first evening it was asked for; written ones always count.
            applies = (prefs.journalEnabled && journalSince.isNotBlank() && day >= journalSince) || written,
            done = written,
            detail = when {
                written -> if (com.sweak.qralarm.plus.mind.Journal.entry(prefs, day)?.routine == true) "En tu rutina de noche" else "Escrita"
                !prefs.journalEnabled -> "Desactivada"
                isToday -> if (prefs.nightRoutineEnabled) "Con tu rutina de noche" else "Esta tarde, 3 líneas"
                else -> "No se escribió"
            }
        )
        return DayWins(day, listOf(wake, routine, goals, focus, word, night, journal))
    }

    /** The last [count] days, oldest first, ending today. */
    fun lastDays(prefs: PlusPrefs, count: Int = 7): List<DayWins> {
        val today = DayPlans.dayKey(prefs, 0)
        val logs = Logs(prefs)
        return (count - 1 downTo 0).map { forDay(prefs, DayPlans.dayKey(prefs, -it), today, logs) }
    }

    /** Days won in a row, up to yesterday, plus today once it is won (today is still being played). */
    fun streak(prefs: PlusPrefs): Int {
        val today = DayPlans.dayKey(prefs, 0)
        val logs = Logs(prefs)
        var streak = if (forDay(prefs, today, today, logs).won) 1 else 0
        var offset = -1
        while (offset > -KEEP_DAYS) {
            val day = forDay(prefs, DayPlans.dayKey(prefs, offset), today, logs)
            if (!day.won) break
            streak++
            offset--
        }
        return streak
    }
}
