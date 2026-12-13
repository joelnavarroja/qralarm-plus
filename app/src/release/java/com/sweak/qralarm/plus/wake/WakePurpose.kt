package com.sweak.qralarm.plus.wake

import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import org.json.JSONObject

/**
 * "Mañana me levanto para…": a reason written the night before, shown big while the alarm rings
 * and during the challenges. Getting up is easier for something than against the alarm. With no
 * reason written, the first goal of the day's plan stands in.
 */
object WakePurpose {

    private fun load(prefs: PlusPrefs): JSONObject = runCatching { JSONObject(prefs.wakePurposeJson ?: "{}") }.getOrDefault(JSONObject())

    fun get(prefs: PlusPrefs, day: String): String = load(prefs).optString(day)

    fun set(prefs: PlusPrefs, day: String, text: String) {
        val o = load(prefs)
        if (text.isBlank()) o.remove(day) else o.put(day, text.trim().take(120))
        // Keep two weeks.
        val cutoff = DayPlans.dayKey(prefs, -14)
        o.keys().asSequence().toList().filter { it < cutoff }.forEach { o.remove(it) }
        prefs.wakePurposeJson = o.toString()
    }

    /** What to show this morning: the reason, or "Hoy: <first goal>", or null. */
    fun forToday(prefs: PlusPrefs): String? {
        val today = DayPlans.dayKey(prefs, 0)
        get(prefs, today).takeIf { it.isNotBlank() }?.let { return it }
        return DayPlans.today(prefs).written.firstOrNull { !it.done }?.text?.let { "Hoy: $it" }
    }
}
