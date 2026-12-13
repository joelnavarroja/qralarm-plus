package com.sweak.qralarm.plus.mind

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.FocusLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar

/**
 * One commitment of "Palabra dada": an action to do every day or every week, in an area of life,
 * at a time (optional) and with the minimum that still counts as keeping your word.
 */
@Serializable
data class WordItem(
    val id: Long,
    val area: String,
    val text: String,
    /** Minute of the day, or -1 for "any time". */
    val minute: Int = -1,
    val minimum: String = "",
    val weekly: Boolean = false
)

/** The commitments and which are done today / this week. */
object Word {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun items(prefs: PlusPrefs): List<WordItem> =
        prefs.wordJson?.let { runCatching { json.decodeFromString<List<WordItem>>(it) }.getOrNull() }.orEmpty()

    fun save(prefs: PlusPrefs, items: List<WordItem>) {
        prefs.wordJson = json.encodeToString(items)
    }

    fun upsert(prefs: PlusPrefs, item: WordItem) {
        val list = items(prefs)
        save(prefs, if (list.any { it.id == item.id }) list.map { if (it.id == item.id) item else it } else list + item)
    }

    fun remove(prefs: PlusPrefs, id: Long) = save(prefs, items(prefs).filter { it.id != id })

    /** Monday of this week, as a day key: weekly checks count for the whole week. */
    private fun weekKey(prefs: PlusPrefs): String {
        val c = Calendar.getInstance().apply {
            timeInMillis = prefs.trustedNow()
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        return "w" + FocusLog.dayKey(c.timeInMillis)
    }

    private fun key(prefs: PlusPrefs, item: WordItem) =
        (if (item.weekly) weekKey(prefs) else DayPlans.dayKey(prefs, 0)) + "/" + item.id

    fun isDone(prefs: PlusPrefs, item: WordItem) = key(prefs, item) in prefs.wordDone

    fun toggle(prefs: PlusPrefs, item: WordItem) {
        val k = key(prefs, item)
        val cutoff = DayPlans.dayKey(prefs, -400)
        // Keep a year and a bit: long rewards on one commitment count all of it.
        val kept = prefs.wordDone.filter { it.removePrefix("w").substringBefore('/') >= cutoff }.toSet()
        prefs.wordDone = if (k in kept) kept - k else kept + k
    }

    /** Done / total for the day's commitments and for the week's. */
    fun progress(prefs: PlusPrefs): Pair<Pair<Int, Int>, Pair<Int, Int>> {
        val all = items(prefs)
        val daily = all.filter { !it.weekly }
        val weekly = all.filter { it.weekly }
        return (daily.count { isDone(prefs, it) } to daily.size) to (weekly.count { isDone(prefs, it) } to weekly.size)
    }

    fun export(prefs: PlusPrefs): String = items(prefs).joinToString("\n") { item ->
        val time = if (item.minute >= 0) " · %02d:%02d".format(item.minute / 60, item.minute % 60) else ""
        val min = if (item.minimum.isNotBlank()) " · mínimo: ${item.minimum}" else ""
        "- [${if (item.weekly) "semanal" else "diaria"}] ${item.area}: ${item.text}$time$min"
    }
}
