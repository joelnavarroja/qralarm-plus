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
    val decision: String = "",
    val detail: String = ""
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
        val keep = entry.detail.isNotBlank() || entry.reason.isNotBlank() || entry.next.isNotBlank() || entry.decision.isNotBlank()
        prefs.reasonsJson = json.encodeToString(if (keep) rest + entry.copy(at = System.currentTimeMillis()) else rest)
    }

    fun area(key: String) = when {
        key.startsWith("goal:") -> "Tareas"
        key.startsWith("extra:") -> "Extras opcionales"
        key.startsWith("word:") -> "Palabra dada"
        key == "win:WAKE" -> "Despertar"
        key == "win:MORNING_ROUTINE" -> "Rutina de mañana"
        key == "win:NIGHT_ROUTINE" -> "Rutina de noche"
        key == "win:FOCUS" -> "Enfoque"
        key == "win:JOURNAL" -> "Bitácora"
        else -> "Otros"
    }

    fun options(key: String) = when (area(key)) {
        "Despertar" -> listOf("Volví a la cama", "Me acosté tarde", "No oí la alarma", "Fallo técnico")
        "Rutina de mañana", "Rutina de noche" -> listOf("No empecé", "Me quedé a medias", "Demasiados pasos", "Fallo técnico")
        "Tareas", "Extras opcionales", "Palabra dada" -> listOf("Era demasiado grande", "Me faltaba algo")
        else -> emptyList()
    } + MISSED

    /** Do not count tonight before it has happened, or a commitment before it existed. */
    fun misses(prefs: PlusPrefs, day: String): List<Miss> {
        val plan = DayPlans.get(prefs, day)
        val goals = plan.written.filter { !it.done }.map { Miss("goal:${it.id}", it.text) }
        val extras = plan.extrasWritten.filter { !it.done }.map { Miss("extra:${it.id}", it.text) }
        val today = DayPlans.dayKey(prefs)
        val words = Word.items(prefs).filter {
            !it.weekly && day >= prefs.wordWinsSince.ifBlank { today } && FocusLog.dayKey(it.id) <= day &&
                "$day/${it.id}" !in prefs.wordDone
        }.map { Miss("word:${it.id}", it.text) }
        val morning = WakeLog.load(prefs).lastOrNull { FocusLog.dayKey(it.ringAt + prefs.clockOffset) == day }
        val skip = mutableSetOf(WinKind.GOALS, WinKind.WORD)
        if (day >= today) skip.addAll(listOf(WinKind.JOURNAL, WinKind.NIGHT_ROUTINE))
        val wins = Wins.forDay(prefs, day).wins.filter { it.applies && !it.done && !it.almost && it.kind !in skip }
            .map { Miss("win:${it.kind.name}", it.kind.title) }.toMutableList()
        if (morning?.isUp == true && (morning.rangAgain || morning.wakeChecksFailed > 0 || morning.snoozes > 0)) {
            wins += Miss("win:WAKE", when {
                morning.rangAgain -> "Volvió a sonar tras apagarla"
                morning.wakeChecksFailed > 0 -> "Comprobación sin respuesta"
                else -> "Pospuse la alarma"
            })
        }
        return wins + goals + words + extras
    }

    data class Pattern(val area: String, val count: Int, val explained: Int, val causes: List<Pair<String, Int>>)

    /** Match by day AND item. A decision to postpone is not a reason, nor is a success. */
    fun patterns(misses: Map<String, List<Miss>>, entries: List<DayReason>): List<Pattern> {
        val byKey = entries.filter { it.missed }.associateBy { it.day to it.key }
        return misses.flatMap { (day, items) -> items.map { day to it.key } }.distinct()
            .groupBy { area(it.second) }.map { (area, keys) ->
                val answered = keys.mapNotNull { byKey[it] }.filter { it.reason.isNotBlank() || it.detail.isNotBlank() }
                val top = top(answered.map { if (it.reason.isNotBlank()) it else it.copy(reason = it.detail) })
                Pattern(area, keys.size, answered.size, top)
            }.sortedByDescending { it.count }
    }

    fun suggestion(cause: String): String? = when (cause) {
        "Volví a la cama" -> "Prueba el aviso del minuto 4 durante 7 días."
        "Me acosté tarde", "Cansado / dormí mal" -> "Adelanta 15 min el inicio de la rutina de noche."
        "No empecé", "Era demasiado grande", "Demasiados pasos" -> "Deja el primer paso en dos minutos."
        "Me quedé a medias" -> "Elige un mínimo para los días complicados."
        "Sin tiempo", "Lo dejé para el final", "Mal planificado" -> "Reserva el primer hueco del día para esto."
        "Me faltaba algo" -> "Deja preparado lo necesario la noche anterior."
        "Se me olvidó" -> "Ponle una hora y un recordatorio."
        "El móvil me distrajo" -> "Bloquea esa app durante la rutina o el trabajo."
        "Fallo técnico" -> "Prueba la función antes de volver a depender de ella."
        else -> null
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
