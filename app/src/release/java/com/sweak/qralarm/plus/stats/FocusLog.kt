package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One pomodoro: finished, or given up before its end. */
@Serializable
data class FocusEntry(
    /** yyyy-MM-dd of [at]. */
    val day: String,
    /** When it ended (trusted millis). */
    val at: Long,
    val minutes: Int,
    val task: String = "",
    /** The goal of the day plan it was for, or "". */
    val goalId: String = "",
    val done: Boolean = true,
    /** Counted by hand: focused without the timer, or finished before it rang. */
    val manual: Boolean = false
)

/** The pomodoros of the last weeks, kept on the phone only. */
object FocusLog {

    private const val KEEP_DAYS = 60
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun dayKey(millis: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))

    fun load(prefs: PlusPrefs): List<FocusEntry> =
        prefs.focusLogJson?.let {
            try {
                json.decodeFromString<List<FocusEntry>>(it)
            } catch (_: Throwable) {
                null
            }
        } ?: emptyList()

    @Synchronized
    fun add(prefs: PlusPrefs, entry: FocusEntry) {
        val cutoff = dayKey(entry.at - KEEP_DAYS * 86_400_000L)
        prefs.focusLogJson = json.encodeToString((load(prefs) + entry).filter { it.day >= cutoff })
    }

    fun doneOn(entries: List<FocusEntry>, day: String) = entries.filter { it.day == day && it.done }

    fun countForGoal(entries: List<FocusEntry>, goalId: String) =
        if (goalId.isBlank()) 0 else entries.count { it.goalId == goalId && it.done }

    /** Pomodoros finished on each of the [days] days up to [today] (trusted millis), oldest first. */
    fun lastDays(entries: List<FocusEntry>, today: Long, days: Int = 7): List<Pair<Calendar, Int>> =
        (days - 1 downTo 0).map { back ->
            val day = Calendar.getInstance().apply {
                timeInMillis = today
                add(Calendar.DAY_OF_YEAR, -back)
            }
            val key = dayKey(day.timeInMillis)
            day to entries.count { it.day == key && it.done }
        }

    /** Days in a row reaching [goal], ending today (if reached already) or yesterday. */
    fun goalStreak(entries: List<FocusEntry>, goal: Int, today: Long): Int {
        if (goal <= 0) return 0
        val day = Calendar.getInstance().apply { timeInMillis = today }
        fun reached() = entries.count { it.day == dayKey(day.timeInMillis) && it.done } >= goal
        if (!reached()) day.add(Calendar.DAY_OF_YEAR, -1)
        var streak = 0
        while (reached() && streak < KEEP_DAYS) {
            streak++
            day.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }
}
