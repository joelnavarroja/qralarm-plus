package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What happened around the alarm, step by step (rang, snoozed, scanned, challenges, the app
 * restarted…), so a morning that did not count can be explained. Kept small: the last [MAX].
 */
object MorningDiary {

    private const val MAX = 120

    class Event(val at: Long, val text: String)

    @Synchronized
    fun log(prefs: PlusPrefs, text: String, now: Long = System.currentTimeMillis()) {
        val array = runCatching { JSONArray(prefs.morningDiaryJson ?: "[]") }.getOrDefault(JSONArray())
        array.put(JSONArray().put(now).put(text))
        val kept = JSONArray()
        for (i in maxOf(0, array.length() - MAX) until array.length()) kept.put(array.get(i))
        prefs.morningDiaryJson = kept.toString()
    }

    fun events(prefs: PlusPrefs): List<Event> = runCatching {
        val array = JSONArray(prefs.morningDiaryJson ?: "[]")
        (0 until array.length()).map { i -> array.getJSONArray(i).let { Event(it.getLong(0), it.getString(1)) } }
    }.getOrDefault(emptyList())

    fun label(event: Event): String =
        SimpleDateFormat("EEE d · HH:mm:ss", Locale.forLanguageTag("es-ES")).format(Date(event.at)) + " — " + event.text
}
