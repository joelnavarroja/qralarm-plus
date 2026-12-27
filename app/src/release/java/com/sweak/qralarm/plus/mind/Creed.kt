package com.sweak.qralarm.plus.mind

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar

/** The three parts of "Mi código". */
enum class CreedPart(val key: String, val title: String, val hint: String) {
    PRINCIPLES(
        "principles", "Mis principios",
        "Lo que defiendes y cómo quieres actuar, pase lo que pase. Una línea por principio."
    ),
    WORD(
        "word", "Palabra dada",
        "Lo que te has comprometido a cumplir, contigo y con los demás."
    ),
    TESTAMENT(
        "testament", "Testamento anual",
        "Si el próximo fuera tu último año, ¿qué dejarías dicho, a quién y qué querrías haber hecho?"
    );

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

/** One saved version of one part. The testament is written once a year: [year] says which. */
@Serializable
data class CreedEntry(val part: String, val text: String, val at: Long, val year: Int = 0)

/**
 * "Mi código": principles, given word and the yearly testament, the things written by hand every
 * morning and night, kept here for good. Every save adds a version: nothing is ever overwritten,
 * so past years and old wordings stay readable.
 */
object Creed {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun year(): Int = Calendar.getInstance().get(Calendar.YEAR)

    /** Keep the writing year as the storage key so drafts and past versions remain intact. */
    fun testamentYear(writtenIn: Int = year()): Int = writtenIn + 1

    fun history(prefs: PlusPrefs): List<CreedEntry> =
        prefs.creedJson?.let { runCatching { json.decodeFromString<List<CreedEntry>>(it) }.getOrNull() }.orEmpty()

    /** The latest text of [part] (of [year], for the testament). */
    fun current(prefs: PlusPrefs, part: CreedPart, year: Int = year()): String =
        history(prefs).lastOrNull { it.part == part.key && (part != CreedPart.TESTAMENT || it.year == year) }?.text.orEmpty()

    /** Years with a testament, newest first. */
    fun testamentYears(prefs: PlusPrefs): List<Int> =
        history(prefs).filter { it.part == CreedPart.TESTAMENT.key }.map { it.year }.distinct().sortedDescending()

    fun versions(prefs: PlusPrefs, part: CreedPart, year: Int = year()): List<CreedEntry> =
        history(prefs).filter { it.part == part.key && (part != CreedPart.TESTAMENT || it.year == year) }.reversed()

    /** Saves [text] as the new version of [part], if it changed. */
    fun save(prefs: PlusPrefs, part: CreedPart, text: String, year: Int = year()): Boolean {
        val clean = text.trimEnd()
        if (clean == current(prefs, part, year)) return false
        val entry = CreedEntry(part.key, clean, System.currentTimeMillis(), if (part == CreedPart.TESTAMENT) year else 0)
        prefs.creedJson = json.encodeToString(history(prefs) + entry)
        return true
    }

    fun isEmpty(prefs: PlusPrefs) = CreedPart.entries.all { current(prefs, it).isBlank() } && Word.items(prefs).isEmpty()

    /** Read or written now: counts for this morning or tonight. */
    fun markRead(prefs: PlusPrefs) {
        val hour = Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }.get(Calendar.HOUR_OF_DAY)
        val day = DayPlans.dayKey(prefs, if (hour < 4) -1 else 0)
        val cutoff = DayPlans.dayKey(prefs, -400)
        prefs.creedDays = (prefs.creedDays + "$day/${if (hour in 4 until 15) "m" else "n"}").filter { it >= cutoff }.toSet()
    }

    fun readToday(prefs: PlusPrefs): Pair<Boolean, Boolean> {
        val day = DayPlans.dayKey(prefs, 0)
        val days = prefs.creedDays
        return ("$day/m" in days) to ("$day/n" in days)
    }

    /** Days in a row (up to today) it was read at least once. */
    fun streak(prefs: PlusPrefs): Int {
        val days = prefs.creedDays.map { it.substringBefore('/') }.toSet()
        var offset = if (DayPlans.dayKey(prefs, 0) in days) 0 else -1
        var streak = 0
        while (DayPlans.dayKey(prefs, offset) in days) {
            streak++
            offset--
        }
        return streak
    }

    /** Everything, as plain text: to keep a copy outside the phone. */
    fun export(prefs: PlusPrefs): String = buildString {
        append("MI CÓDIGO\n\n")
        append(CreedPart.PRINCIPLES.title.uppercase()).append('\n')
            .append(current(prefs, CreedPart.PRINCIPLES).ifBlank { "(vacío)" }).append("\n\n")
        append(CreedPart.WORD.title.uppercase()).append('\n')
        Word.export(prefs).takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
        current(prefs, CreedPart.WORD).takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
        append('\n')
        testamentYears(prefs).forEach { y ->
            append("TESTAMENTO ${testamentYear(y)}\n").append(current(prefs, CreedPart.TESTAMENT, y)).append("\n\n")
        }
    }.trim()
}
