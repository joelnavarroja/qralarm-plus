package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar

/** One morning: from the first ring until the user is up, with everything that happened. */
@Serializable
data class Morning(
    val ringAt: Long,
    val dismissedAt: Long = 0,
    val snoozes: Int = 0,
    val wakeChecksPassed: Int = 0,
    val wakeChecksFailed: Int = 0,
    val routineDone: Boolean = false,
    /** Why it was not a clean morning, as the user put it. */
    val reason: String = ""
) {
    /** Minutes from the first ring until the code was scanned, or null if it never was. */
    val minutesToGetUp: Long? get() = if (dismissedAt > 0) (dismissedAt - ringAt) / 60_000L else null

    /** Up at the first ring and stayed up. */
    val isClean: Boolean get() = dismissedAt > 0 && snoozes == 0 && wakeChecksFailed == 0
}

/**
 * A small diary of mornings, kept on the phone only. A morning starts with the first ring;
 * rings within the next hours (snoozes, failed wake-up checks) belong to the same morning.
 */
object WakeLog {

    private const val MORNING_SPAN_MS = 3 * 3_600_000L
    private const val MAX_ENTRIES = 90
    private val json = Json { ignoreUnknownKeys = true }

    fun load(prefs: PlusPrefs): List<Morning> =
        prefs.wakeLogJson?.let {
            try {
                json.decodeFromString<List<Morning>>(it)
            } catch (_: Throwable) {
                null
            }
        } ?: emptyList()

    private fun save(prefs: PlusPrefs, mornings: List<Morning>) {
        prefs.wakeLogJson = json.encodeToString(mornings.takeLast(MAX_ENTRIES))
    }

    @Synchronized
    private fun updateCurrent(prefs: PlusPrefs, now: Long, change: (Morning) -> Morning) {
        val mornings = load(prefs)
        val current = mornings.lastOrNull() ?: return
        if (now - current.ringAt > MORNING_SPAN_MS) return
        save(prefs, mornings.dropLast(1) + change(current))
    }

    @Synchronized
    fun onRing(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) {
        val mornings = load(prefs)
        val current = mornings.lastOrNull()
        if (current != null && now - current.ringAt <= MORNING_SPAN_MS) return
        save(prefs, mornings + Morning(ringAt = now))
    }

    fun onSnooze(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) =
        updateCurrent(prefs, now) { it.copy(snoozes = it.snoozes + 1) }

    /** Only the first dismissal counts as getting up; later ones come from failed wake-up checks. */
    fun onDismiss(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) =
        updateCurrent(prefs, now) { if (it.dismissedAt == 0L) it.copy(dismissedAt = now) else it }

    fun onWakeCheck(prefs: PlusPrefs, passed: Boolean, now: Long = System.currentTimeMillis()) =
        updateCurrent(prefs, now) {
            if (passed) it.copy(wakeChecksPassed = it.wakeChecksPassed + 1)
            else it.copy(wakeChecksFailed = it.wakeChecksFailed + 1)
        }

    fun onRoutineDone(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) =
        updateCurrent(prefs, now) { it.copy(routineDone = true) }

    /** Quick answers for "why?" on a morning that did not go well. */
    val REASONS = listOf(
        "Me acosté tarde",
        "Muy cansado",
        "Frío u oscuridad",
        "Fin de semana",
        "Enfermo",
        "Sin motivo claro"
    )

    @Synchronized
    fun setReason(prefs: PlusPrefs, ringAt: Long, reason: String) {
        val mornings = load(prefs)
        save(prefs, mornings.map { if (it.ringAt == ringAt) it.copy(reason = reason.trim()) else it })
    }

    /** The reasons given most often in the last [days] days, most frequent first. */
    fun topReasons(mornings: List<Morning>, days: Int = 14, now: Long = System.currentTimeMillis()): List<Pair<String, Int>> =
        mornings.filter { it.reason.isNotBlank() && now - it.ringAt <= days * 86_400_000L }
            .groupingBy { it.reason }.eachCount()
            .entries.sortedByDescending { it.value }
            .map { it.key to it.value }

    /** Clean mornings in a row, counting back from the latest one. */
    fun streak(mornings: List<Morning>): Int = mornings.asReversed().takeWhile { it.isClean }.size

    /** Share of clean mornings among those of the last [days] days. */
    fun cleanShare(mornings: List<Morning>, days: Int, now: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val since = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, -days)
        }.timeInMillis
        val recent = mornings.filter { it.ringAt >= since }
        return recent.count { it.isClean } to recent.size
    }
}
