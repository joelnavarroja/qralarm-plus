package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.mind.WordItem
import com.sweak.qralarm.plus.plan.DayPlans
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * What you keep and what you do not, over the last days: per kind of win, per commitment of your
 * word, the goals left undone and the weekday that costs you most. Only finished days count:
 * today is still being played.
 */
object Compliance {

    class Missed(val day: String, val detail: String)

    class KindStats(val kind: WinKind, val applied: Int, val done: Int, val missed: List<Missed>) {
        val rate: Float get() = if (applied == 0) 0f else done.toFloat() / applied
    }

    class WordStats(val item: WordItem, val applied: Int, val done: Int, val streak: Int, val missed: List<String>) {
        val rate: Float get() = if (applied == 0) 0f else done.toFloat() / applied
    }

    class Report(
        val days: Int,
        val kinds: List<KindStats>,
        val words: List<WordStats>,
        /** Goals of the day left undone: (day, text), newest first. */
        val undoneGoals: List<Pair<String, String>>,
        /** The weekday with the lowest share of days won, and that share (null with too few days). */
        val hardestWeekday: Pair<String, Float>?,
        val bestWeekday: Pair<String, Float>?
    )

    private val keyFormat get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val Spanish = Locale("es", "ES")

    fun dayLabel(day: String): String = runCatching {
        SimpleDateFormat("EEE d", Spanish).format(keyFormat.parse(day)!!)
    }.getOrDefault(day)

    private fun weekdayName(day: String): String = runCatching {
        SimpleDateFormat("EEEE", Spanish).format(keyFormat.parse(day)!!)
    }.getOrDefault(day)

    private fun mondayKey(day: String): String = runCatching {
        val c = Calendar.getInstance().apply { time = keyFormat.parse(day)!! }
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) c.add(Calendar.DAY_OF_YEAR, -1)
        keyFormat.format(c.time)
    }.getOrDefault(day)

    fun report(prefs: PlusPrefs, days: Int): Report {
        // Finished days only: the last [days] before today.
        val all = Wins.lastDays(prefs, days + 1).dropLast(1)
        val kinds = WinKind.entries.map { kind ->
            val wins = all.map { d -> d.day to d.wins.first { it.kind == kind } }.filter { it.second.applies }
            KindStats(
                kind,
                applied = wins.size,
                done = wins.count { it.second.done },
                missed = wins.filter { !it.second.done }.map { Missed(it.first, it.second.detail + if (it.second.almost) " · casi" else "") }.asReversed()
            )
        }

        val done = prefs.wordDone
        val since = prefs.wordWinsSince
        val keys = all.map { it.day }.filter { since.isBlank() || it >= since }
        val words = Word.items(prefs).map { item ->
            if (item.weekly) {
                val weeks = keys.map { mondayKey(it) }.distinct()
                val ok = weeks.map { "w$it/${item.id}" in done }
                WordStats(item, weeks.size, ok.count { it }, ok.reversed().takeWhile { it }.size,
                    weeks.filterIndexed { i, _ -> !ok[i] }.map { "semana del ${dayLabel(it)}" }.asReversed())
            } else {
                val ok = keys.map { "$it/${item.id}" in done }
                WordStats(item, keys.size, ok.count { it }, ok.reversed().takeWhile { it }.size,
                    keys.filterIndexed { i, _ -> !ok[i] }.map { dayLabel(it) }.asReversed())
            }
        }.filter { it.applied > 0 }.sortedBy { it.rate }

        val plans = DayPlans.loadAll(prefs).associateBy { it.day }
        val undone = all.asReversed().flatMap { d ->
            plans[d.day]?.written.orEmpty().filter { !it.done }.map { d.day to it.text.trim() }
        }

        val byWeekday = all.filter { it.possible > 0 }.groupBy { weekdayName(it.day) }
            .filterValues { it.size >= 2 }
            .mapValues { (_, list) -> list.count { it.won }.toFloat() / list.size }
        val hardest = byWeekday.minByOrNull { it.value }?.toPair()
        val best = byWeekday.maxByOrNull { it.value }?.toPair()

        return Report(
            days, kinds.filter { it.applied > 0 }, words, undone,
            hardest?.takeIf { best != null && best.second - it.second >= 0.25f },
            best?.takeIf { hardest != null && it.second - hardest.second >= 0.25f }
        )
    }
}
