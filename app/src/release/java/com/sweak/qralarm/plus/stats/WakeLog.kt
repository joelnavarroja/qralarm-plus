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
    val reason: String = "",
    /** The last scan after the alarm rang again (back asleep): the real moment you got up. */
    val upAgainAt: Long = 0,
    /** Got up, but the app missed the scan (it restarted): told afterwards, by hand. */
    val recovered: Boolean = false,
    val routineStarted: Long = 0,
    val trialChecked: Boolean = false,
    val trialTechnicalIssue: Boolean = false,
    val trialResponse: String = "",
    val rerangAt: Long = 0
) {
    /** When you were really up: the first scan, or the last one if it had to ring again. */
    val upAt: Long get() = if (upAgainAt > dismissedAt) upAgainAt else dismissedAt

    /** It had to ring again after the first scan (a wake-up check or a routine step missed). */
    val rangAgain: Boolean get() = upAgainAt > 0 || rerangAt > 0

    /** Seconds from the first ring until you were really up, or null if the code was never scanned. */
    val secondsToGetUp: Long? get() = if (dismissedAt > 0) ((upAt - ringAt) / 1000L).coerceAtLeast(0) else null

    /** Minutes from the first ring until the code was scanned, or null if it never was. */
    val minutesToGetUp: Long? get() = secondsToGetUp?.div(60)

    /** Up and the code scanned: every morning like this counts, however long it took. */
    val isUp: Boolean get() = dismissedAt > 0
}

/**
 * A small diary of mornings, kept on the phone only. A morning starts with the first ring;
 * rings within the next hours (snoozes, failed wake-up checks) belong to the same morning.
 */
object WakeLog {

    /** A long, bad morning (snoozes, back to sleep) still counts as one: up to 6 h after the first ring. */
    private const val MORNING_SPAN_MS = 6 * 3_600_000L
    /** More than a year: the medals and points of the wake-up game are read from here. */
    private const val MAX_ENTRIES = 400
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

    /** The morning being played (rang less than 6 h ago), if any. */
    fun current(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Morning? =
        load(prefs).lastOrNull()?.takeIf { now - it.ringAt <= MORNING_SPAN_MS }

    /** Returns true when the current morning changed. */
    @Synchronized
    private fun updateCurrent(prefs: PlusPrefs, now: Long, change: (Morning) -> Morning): Boolean {
        val mornings = load(prefs)
        val current = mornings.lastOrNull() ?: return false
        if (now - current.ringAt > MORNING_SPAN_MS) return false
        val changed = change(current)
        if (changed == current) return false
        save(prefs, mornings.dropLast(1) + changed)
        return true
    }

    @Synchronized
    fun onRing(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) {
        val mornings = load(prefs)
        val current = mornings.lastOrNull()
        if (current != null && now - current.ringAt <= MORNING_SPAN_MS) {
            if (current.dismissedAt > 0 && current.rerangAt == 0L) {
                updateCurrent(prefs, now) { it.copy(rerangAt = now) }
            }
            return
        }
        // Routine already done before this alarm: the morning starts with it done.
        val early = prefs.earlyMorningDone == FocusLog.dayKey(now + prefs.clockOffset)
        save(prefs, mornings + Morning(ringAt = now, routineDone = early))
    }

    fun onRoutineStart(prefs: PlusPrefs, now: Long) {
        updateCurrent(prefs, now) {
            if (it.dismissedAt in 1..now && it.routineStarted == 0L) it.copy(routineStarted = now) else it
        }
    }

    fun trialEvent(prefs: PlusPrefs, response: String = "", technical: Boolean = false) {
        updateCurrent(prefs, System.currentTimeMillis()) {
            it.copy(trialChecked = true, trialTechnicalIssue = it.trialTechnicalIssue || technical,
                trialResponse = response.ifBlank { it.trialResponse })
        }
    }

    fun onSnooze(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) {
        updateCurrent(prefs, now) { it.copy(snoozes = it.snoozes + 1) }
    }

    /**
     * The first dismissal is getting up. A later one comes after the alarm rang again (you went
     * back to sleep): then the time to get up runs until that last scan.
     * Returns true for the first one: the moment to celebrate.
     */
    fun onDismiss(prefs: PlusPrefs, now: Long = System.currentTimeMillis(), ringStartedAt: Long = 0): Boolean {
        var first = false
        val found = updateCurrent(prefs, now) {
            if (it.dismissedAt == 0L) { first = true; it.copy(dismissedAt = now) } else it.copy(upAgainAt = now)
        }
        if (!found) synchronized(this) {
            // The ring was not logged (the protection was off when it started, or it lasted for
            // hours): the morning still counts, from when this ring started.
            val mornings = load(prefs)
            val last = mornings.lastOrNull()
            if (last == null || now - last.ringAt > MORNING_SPAN_MS) {
                val start = ringStartedAt.takeIf { it in 1 until now } ?: now
                save(prefs, mornings + Morning(ringAt = start, dismissedAt = now))
                first = true
            }
        }
        return first
    }

    fun onWakeCheck(prefs: PlusPrefs, passed: Boolean, now: Long = System.currentTimeMillis()) {
        updateCurrent(prefs, now) {
            if (passed) it.copy(wakeChecksPassed = it.wakeChecksPassed + 1)
            else it.copy(wakeChecksFailed = it.wakeChecksFailed + 1)
        }
    }

    /** False when no alarm has rung yet this morning (the routine was done early). */
    fun onRoutineDone(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Boolean {
        val current = load(prefs).lastOrNull()
        if (current == null || now - current.ringAt > MORNING_SPAN_MS) return false
        updateCurrent(prefs, now) { it.copy(routineDone = true) }
        return true
    }

    /** The morning routine already counts for today (after the alarm, or done before it). */
    fun routineDoneToday(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Boolean {
        val today = com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0)
        if (prefs.earlyMorningDone == today) return true
        val current = load(prefs).lastOrNull() ?: return false
        return now - current.ringAt <= MORNING_SPAN_MS && current.routineDone
    }

    /** Quick notes on what shaped a morning (both ways): to see what helps you most. */
    val REASONS = listOf(
        "Dormí bien",
        "Me acosté pronto",
        "Me acosté tarde",
        "Muy cansado",
        "Frío u oscuridad",
        "Fin de semana",
        "Enfermo"
    )

    /** "45 s", "3 min", "3 min 20 s". */
    fun timeLabel(seconds: Long): String = when {
        seconds < 60 -> "$seconds s"
        seconds % 60 == 0L || seconds >= 20 * 60 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }

    /** Average seconds to get up over the last [count] mornings up (null with none). */
    fun averageSeconds(mornings: List<Morning>, count: Int = 7): Long? =
        mornings.mapNotNull { it.secondsToGetUp }.takeLast(count).takeIf { it.isNotEmpty() }?.average()?.toLong()

    /** The fastest morning ever logged, in seconds. */
    fun bestSeconds(mornings: List<Morning>): Long? = mornings.mapNotNull { it.secondsToGetUp }.minOrNull()

    /** How many mornings can be recovered by hand in [RECOVER_WINDOW_DAYS] days: a mishap, never the norm. */
    const val RECOVER_MAX = 2
    const val RECOVER_WINDOW_DAYS = 30

    /** A morning that rang, was not scanned, and is recent enough (2 days) to be recovered. */
    fun canRecover(prefs: PlusPrefs, morning: Morning, now: Long = System.currentTimeMillis()): Boolean =
        !morning.isUp && now - morning.ringAt < 2 * 86_400_000L && recoveriesLeft(prefs, now) > 0

    fun recoveriesLeft(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Int =
        RECOVER_MAX - load(prefs).count { it.recovered && now - it.ringAt < RECOVER_WINDOW_DAYS * 86_400_000L }

    /** You got up [minutes] after the first ring, but the app missed it: the morning counts. */
    fun recover(prefs: PlusPrefs, ringAt: Long, minutes: Int) {
        val mornings = load(prefs)
        save(prefs, mornings.map {
            if (it.ringAt == ringAt && !it.isUp) it.copy(dismissedAt = ringAt + minutes.coerceIn(0, 360) * 60_000L, recovered = true) else it
        })
    }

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

    /** The mornings of the last [days] days. */
    fun recent(mornings: List<Morning>, days: Int, now: Long = System.currentTimeMillis()): List<Morning> {
        val since = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, -days)
        }.timeInMillis
        return mornings.filter { it.ringAt >= since }
    }
}
