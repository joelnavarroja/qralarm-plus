package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import org.json.JSONObject

/**
 * How you slept, asked once in the morning. A bad night makes the day a "día de mínimos": every
 * commitment asks only for its minimum, and doing that still counts. Never zero.
 */
object Sleep {

    enum class Night(val key: String, val label: String, val emoji: String) {
        BAD("bad", "Mal", "😴"), SO("so", "Regular", "😐"), GOOD("good", "Bien", "🙂");

        companion object {
            fun of(key: String?) = entries.firstOrNull { it.key == key }
        }
    }

    private const val KEEP_DAYS = 400

    private fun load(prefs: PlusPrefs): MutableMap<String, String> = try {
        val o = JSONObject(prefs.sleepJson ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }.toMutableMap()
    } catch (_: Throwable) {
        mutableMapOf()
    }

    fun forDay(prefs: PlusPrefs, day: String): Night? = Night.of(load(prefs)[day])

    fun today(prefs: PlusPrefs): Night? = forDay(prefs, DayPlans.dayKey(prefs, 0))

    fun set(prefs: PlusPrefs, night: Night) {
        val cutoff = DayPlans.dayKey(prefs, -KEEP_DAYS)
        val map = load(prefs).filterKeys { it >= cutoff }.toMutableMap()
        map[DayPlans.dayKey(prefs, 0)] = night.key
        prefs.sleepJson = JSONObject(map as Map<*, *>).toString()
    }

    /** Slept badly last night: today the minimum is enough. */
    fun minimumDay(prefs: PlusPrefs): Boolean = today(prefs) == Night.BAD
}
