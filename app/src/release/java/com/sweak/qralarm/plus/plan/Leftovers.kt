package com.sweak.qralarm.plus.plan

import android.content.Context
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.mind.WordItem

/**
 * What yesterday left undone (its goals, its extras and the daily commitments of Palabra dada),
 * for a second chance today. Yesterday stays as it was: this only adds something to do today.
 */
object Leftovers {

    /** [text] is how it reads in today's plan; [fromWord] = a commitment; [extra] = an «if there is time». */
    data class Item(val text: String, val fromWord: Boolean = false, val extra: Boolean = false, val minute: Int = -1)

    fun pending(prefs: PlusPrefs): List<Item> {
        val today = DayPlans.today(prefs)
        if (prefs.leftoversClosedDay == today.day) return emptyList()
        val day = DayPlans.dayKey(prefs, -1)
        val yesterday = DayPlans.get(prefs, day)
        val tasks = yesterday.written.filter { !it.done }.map { Item(it.text.trim(), minute = it.minute) } +
            yesterday.extrasWritten.filter { !it.done }.map { Item(it.text.trim(), extra = true, minute = it.minute) }
        val words = if (prefs.wordWinsSince.isBlank() || day < prefs.wordWinsSince) emptyList()
        else Word.items(prefs).filter { it.missedOn(day, prefs.wordDone) }.map { Item("${it.text.trim()} (de ayer)", fromWord = true) }
        val planned = (today.written + today.extrasWritten).map { it.text.trim().lowercase() }.toSet()
        return (tasks + words).distinctBy { it.text.lowercase() }.filter { it.text.lowercase() !in planned }
    }

    /** Ids are creation times: one made today was not missed yesterday. */
    private fun WordItem.missedOn(day: String, done: Set<String>) =
        !weekly && "$day/$id" !in done && com.sweak.qralarm.plus.stats.FocusLog.dayKey(id) <= day

    /** An extra stays an extra; the rest go into today's goals while there is room, then among the extras. */
    fun bring(context: Context, items: List<Item>) {
        val prefs = PlusPrefs(context)
        val (extras, main) = items.partition { it.extra }
        val yesterday = DayPlans.dayKey(prefs, -1)
        // Its time comes along only if today it is still to come.
        val now = java.util.Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }
            .let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
        fun Item.time() = if (minute > now) minute else -1
        main.forEach { DayPlans.moveGoal(context, yesterday, it.text, 1, it.time()) }
        if (extras.isNotEmpty()) {
            val today = DayPlans.today(prefs)
            DayPlans.save(context, today.copy(extras = today.extrasWritten + extras.map { Goal(text = it.text, minute = it.time()) }))
        }
    }

    /** «Dejarlo ir»: not asked again today. */
    fun close(prefs: PlusPrefs) {
        prefs.leftoversClosedDay = DayPlans.dayKey(prefs, 0)
    }
}
