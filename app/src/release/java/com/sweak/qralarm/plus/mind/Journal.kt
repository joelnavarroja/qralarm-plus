package com.sweak.qralarm.plus.mind

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar

/** One evening of the journal: three short lines, or "done on paper". */
@Serializable
data class JournalEntry(
    val day: String,
    val win: String = "",
    val better: String = "",
    val tomorrow: String = "",
    val paper: Boolean = false,
    val at: Long = 0,
    /** Done as part of the night routine (the journal step is there). */
    val routine: Boolean = false
)

/**
 * "Bitácora": three lines, early in the evening (after dinner, with the evening review) instead
 * of last thing when you are already too tired. One win, one thing to do better, the first thing
 * tomorrow. Missed? Yesterday's still counts until noon: never miss two in a row.
 */
object Journal {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private const val KEEP_DAYS = 400
    /** Until this hour, a missing entry of last evening can still be written. */
    const val RECOVER_UNTIL_HOUR = 12

    val PROMPTS = listOf(
        "Una victoria de hoy" to "Lo que salió bien, aunque sea pequeño",
        "Qué mejoraría" to "Una sola cosa, concreta",
        "Lo primero de mañana" to "La primera acción al levantarte"
    )

    fun all(prefs: PlusPrefs): List<JournalEntry> =
        prefs.journalJson?.let { runCatching { json.decodeFromString<List<JournalEntry>>(it) }.getOrNull() }.orEmpty()

    fun entry(prefs: PlusPrefs, day: String): JournalEntry? = all(prefs).firstOrNull { it.day == day }

    fun isDone(prefs: PlusPrefs, day: String) = entry(prefs, day) != null

    fun save(prefs: PlusPrefs, entry: JournalEntry) {
        val cutoff = DayPlans.dayKey(prefs, -KEEP_DAYS)
        prefs.journalJson = json.encodeToString(
            (all(prefs).filter { it.day != entry.day && it.day >= cutoff } + entry.copy(at = System.currentTimeMillis())).sortedBy { it.day }
        )
        if (prefs.journalSince.isBlank()) prefs.journalSince = entry.day
    }

    private fun hour(prefs: PlusPrefs) =
        Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }.get(Calendar.HOUR_OF_DAY)

    /** Last evening's, missing, and still in time to save it (before noon). */
    fun canRecover(prefs: PlusPrefs): Boolean =
        prefs.journalEnabled && hour(prefs) < RECOVER_UNTIL_HOUR && !isDone(prefs, DayPlans.dayKey(prefs, -1)) &&
            prefs.journalSince.isNotBlank() && DayPlans.dayKey(prefs, -1) >= prefs.journalSince

    /** The evening being written now: last evening's in the morning if it is missing, else today's. */
    fun targetDay(prefs: PlusPrefs): String = if (canRecover(prefs)) DayPlans.dayKey(prefs, -1) else DayPlans.dayKey(prefs, 0)

    /** Evenings written of the last [days] (today counted only once written). */
    fun doneOfLast(prefs: PlusPrefs, days: Int = 30): Int {
        val written = all(prefs).map { it.day }.toSet()
        return (0 until days).count { DayPlans.dayKey(prefs, -it) in written }
    }
}
