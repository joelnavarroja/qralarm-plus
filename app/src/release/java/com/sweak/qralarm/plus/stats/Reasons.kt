package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.plan.DayPlans
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Why something was not done (or what helped it get done), told on the day: kept to look back at
 * in the weekly review and learn from it. [key] says what it is about ("goal:<id>", "word:<id>",
 * "win:<kind>", "help" for the day, "won:<what>" for a celebration).
 */
@Serializable
data class DayReason(
    val day: String,
    val key: String,
    val item: String,
    val missed: Boolean,
    val reason: String = "",
    val next: String = "",
    val at: Long = 0,
    /** What was decided for it: «→ mañana», «Reformulada: …», «La suelto». */
    val decision: String = ""
)

/** Something of the day that was not done, to ask why. */
class Miss(val key: String, val item: String)

object Reasons {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private const val KEEP_DAYS = 400

    val MISSED = listOf(
        "Cansado / dormí mal", "Sin tiempo", "Se me olvidó", "No me apetecía",
        "Lo dejé para el final", "Un imprevisto", "Mal planificado", "El móvil me distrajo"
    )
    val HELPED = listOf(
        "Lo hice pronto", "Lo tenía preparado", "Dormí bien", "Tenía ganas",
        "Me lo recordó la app", "Hice el mínimo", "Pensé en mi para qué", "Con alguien"
    )

    fun all(prefs: PlusPrefs): List<DayReason> =
        prefs.reasonsJson?.let { runCatching { json.decodeFromString<List<DayReason>>(it) }.getOrNull() }.orEmpty()

    fun get(prefs: PlusPrefs, day: String, key: String): DayReason? = all(prefs).firstOrNull { it.day == day && it.key == key }

    /** Saves (or replaces) what was said about [DayReason.key] that day; an empty one is removed. */
    fun put(prefs: PlusPrefs, entry: DayReason) {
        val cutoff = DayPlans.dayKey(prefs, -KEEP_DAYS)
        val rest = all(prefs).filter { !(it.day == entry.day && it.key == entry.key) && it.day >= cutoff }
        val keep = entry.reason.isNotBlank() || entry.next.isNotBlank() || entry.decision.isNotBlank()
        prefs.reasonsJson = json.encodeToString(if (keep) rest + entry.copy(at = System.currentTimeMillis()) else rest)
    }

    /** What did not get done on [day]: goals, daily commitments and the wins that applied. */
    fun misses(prefs: PlusPrefs, day: String): List<Miss> {
        val goals = DayPlans.get(prefs, day).written.filter { !it.done }.map { Miss("goal:${it.id}", it.text) }
        val words = Word.items(prefs).filter { !it.weekly && "$day/${it.id}" !in prefs.wordDone }.map { Miss("word:${it.id}", it.text) }
        val skip = setOf(WinKind.GOALS, WinKind.WORD, WinKind.JOURNAL, WinKind.NIGHT_ROUTINE)
        val wins = Wins.forDay(prefs, day).wins.filter { it.applies && !it.done && it.kind !in skip }.map { Miss("win:${it.kind.name}", it.kind.title) }
        return goals + words + wins
    }

    /** Every entry of the week starting on [monday] ("yyyy-MM-dd"), oldest first. */
    fun week(prefs: PlusPrefs, monday: String): List<DayReason> {
        val end = runCatching {
            val f = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            val c = java.util.Calendar.getInstance().apply { time = f.parse(monday)!!; add(java.util.Calendar.DAY_OF_YEAR, 6) }
            f.format(c.time)
        }.getOrDefault(monday)
        return all(prefs).filter { it.day in monday..end }.sortedBy { it.day }
    }

    /** The reasons said most, most first, with how many times (several per entry, "a|b"). */
    fun top(entries: List<DayReason>): List<Pair<String, Int>> =
        entries.flatMap { it.reason.split('|') }.filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
}
