package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.json.Json
import java.util.Calendar

/** What one morning was worth: points only ever add up, and the faster, the more. */
class MorningScore(val points: Int, val parts: List<Pair<String, Int>>, val record: Boolean, val beatAverage: Boolean)

/** A level of the wake-up game, from the points of every morning so far. */
class WakeLevel(val number: Int, val name: String, val points: Int, val from: Int, val to: Int) {
    val progress: Float get() = ((points - from).toFloat() / (to - from)).coerceIn(0f, 1f)
    val toNext: Int get() = to - points
}

enum class MedalTier(val label: String, val color: Long) {
    BRONZE("Bronce", 0xFFCD7F32),
    SILVER("Plata", 0xFFC9D1D9),
    GOLD("Oro", 0xFFF2B33D),
    PLATINUM("Platino", 0xFF7FE3D6),
    DIAMOND("Diamante", 0xFF9FC5FF)
}

/** A medal with five tiers, each one won at a count: [counts] has one per tier. */
enum class Medal(val title: String, val what: String, val counts: List<Int>) {
    UP("Constancia", "mañanas en pie", listOf(3, 14, 30, 90, 200)),
    FAST("Rayo", "mañanas en pie en menos de 3 min", listOf(1, 7, 20, 50, 120)),
    FLASH("Relámpago", "mañanas en pie en menos de 1 min", listOf(1, 5, 15, 40, 100)),
    NO_SNOOZE("Sin aplazar", "mañanas sin aplazar", listOf(1, 7, 25, 60, 150)),
    RUN("Racha de fuego", "mañanas seguidas en menos de 5 min (tu mejor racha)", listOf(3, 7, 14, 21, 30)),
    RECORD("Récord", "récords personales batidos", listOf(1, 3, 6, 10, 15)),
    FULL("Mañana completa", "mañanas en pie y con la rutina hecha", listOf(1, 7, 20, 50, 120)),
    WEEKEND("Fin de semana de acero", "sábados o domingos en pie en menos de 10 min", listOf(1, 4, 10, 25, 50));

    val id: String get() = name.lowercase()
}

/** A medal as it stands: its tier (null = not yet), the count and the next goal. */
class MedalState(val medal: Medal, val tier: MedalTier?, val count: Int) {
    val next: Int? get() = medal.counts.getOrNull((tier?.ordinal ?: -1) + 1)
    val previous: Int get() = tier?.let { medal.counts[it.ordinal] } ?: 0
    val progress: Float get() = next?.let { ((count - previous).toFloat() / (it - previous)).coerceIn(0f, 1f) } ?: 1f
}

/**
 * Getting up as a game: every morning up earns points (more the faster, never less than for
 * staying in bed), points make levels, and medals mark what you build over time. Everything is
 * read from [WakeLog]; only the medals already won are kept apart, so they are never lost.
 */
object WakeGame {

    private val json = Json { ignoreUnknownKeys = true }

    const val RUN_SECONDS = 5 * 60L

    val LEVEL_NAMES = listOf(
        "Primer rayo", "Despierto", "Madrugador", "Amanecer", "Sol naciente",
        "Gallo de acero", "Rayo de luz", "Fénix", "Señor del alba", "Leyenda del amanecer", "Sol invicto"
    )

    /** Points of each morning, in the order of [mornings], judged against the ones before it. */
    fun scores(mornings: List<Morning>): List<MorningScore?> {
        var best: Long? = null
        val window = ArrayDeque<Long>()
        return mornings.map { m ->
            val s = m.secondsToGetUp ?: return@map null
            val parts = mutableListOf<Pair<String, Int>>()
            parts += "En pie" to 10
            when {
                s <= 60 -> parts += "En menos de 1 min" to 40
                s <= 180 -> parts += "En menos de 3 min" to 30
                s <= 300 -> parts += "En menos de 5 min" to 20
                s <= 600 -> parts += "En menos de 10 min" to 10
            }
            if (m.snoozes == 0) parts += "Sin aplazar" to 10
            val average = window.takeIf { it.isNotEmpty() }?.average()
            val beat = average != null && s < average
            if (beat) parts += "Mejor que tu media" to 15
            val record = best != null && s < best!!
            if (record) parts += "¡Récord personal!" to 25
            if (m.routineDone) parts += "Rutina hecha" to 15
            best = minOf(best ?: s, s)
            window.addLast(s)
            if (window.size > 7) window.removeFirst()
            MorningScore(parts.sumOf { it.second }, parts, record, beat)
        }
    }

    fun totalPoints(mornings: List<Morning>): Int = scores(mornings).sumOf { it?.points ?: 0 }

    /** Level n starts at 50·n·(n+1) points: 0, 100, 300, 600, 1000… */
    fun level(points: Int): WakeLevel {
        var n = 0
        while (50 * (n + 1) * (n + 2) <= points) n++
        val name = LEVEL_NAMES.getOrNull(n) ?: "${LEVEL_NAMES.last()} ${n - LEVEL_NAMES.size + 2}"
        return WakeLevel(n + 1, name, points, 50 * n * (n + 1), 50 * (n + 1) * (n + 2))
    }

    /** Mornings in a row, ending with the latest, up in under 5 min. */
    fun currentRun(mornings: List<Morning>): Int =
        mornings.asReversed().takeWhile { (it.secondsToGetUp ?: Long.MAX_VALUE) <= RUN_SECONDS }.size

    private fun bestRun(mornings: List<Morning>): Int {
        var best = 0
        var run = 0
        mornings.forEach { m ->
            run = if ((m.secondsToGetUp ?: Long.MAX_VALUE) <= RUN_SECONDS) run + 1 else 0
            best = maxOf(best, run)
        }
        return best
    }

    private fun isWeekend(m: Morning) = Calendar.getInstance().apply { timeInMillis = m.ringAt }
        .get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }

    private fun count(medal: Medal, mornings: List<Morning>, scores: List<MorningScore?>): Int {
        val up = mornings.filter { it.isUp }
        return when (medal) {
            Medal.UP -> up.size
            Medal.FAST -> up.count { it.secondsToGetUp!! <= 180 }
            Medal.FLASH -> up.count { it.secondsToGetUp!! <= 60 }
            Medal.NO_SNOOZE -> up.count { it.snoozes == 0 }
            Medal.RUN -> bestRun(mornings)
            Medal.RECORD -> scores.count { it?.record == true }
            Medal.FULL -> up.count { it.routineDone }
            Medal.WEEKEND -> up.count { isWeekend(it) && it.secondsToGetUp!! <= 600 }
        }
    }

    private fun tierFor(medal: Medal, count: Int): Int = medal.counts.indexOfLast { count >= it }

    private fun stored(prefs: PlusPrefs): Map<String, Int> =
        prefs.wakeMedalsJson?.let { runCatching { json.decodeFromString<Map<String, Int>>(it) }.getOrNull() } ?: emptyMap()

    /** Every medal as it stands (a tier already won stays, even if old mornings rolled off). */
    fun medals(prefs: PlusPrefs, mornings: List<Morning> = WakeLog.load(prefs)): List<MedalState> {
        val scores = scores(mornings)
        val kept = stored(prefs)
        return Medal.entries.map { medal ->
            val count = count(medal, mornings, scores)
            val tier = maxOf(tierFor(medal, count), kept[medal.id] ?: -1)
            MedalState(medal, MedalTier.entries.getOrNull(tier), maxOf(count, if (tier >= 0) medal.counts[tier] else 0))
        }
    }

    /** Medals (or higher tiers) won since the last call; they are saved as won. */
    fun claimNew(prefs: PlusPrefs, mornings: List<Morning> = WakeLog.load(prefs)): List<MedalState> {
        val kept = stored(prefs)
        val now = medals(prefs, mornings)
        val fresh = now.filter { it.tier != null && it.tier.ordinal > (kept[it.medal.id] ?: -1) }
        if (fresh.isNotEmpty()) {
            prefs.wakeMedalsJson = json.encodeToString(now.filter { it.tier != null }.associate { it.medal.id to it.tier!!.ordinal })
        }
        return fresh
    }
}
