package com.sweak.qralarm.plus.plan

import android.content.Context
import com.sweak.qralarm.plus.PlusPrefs

/** Only unfinished tasks and extras. Palabra dada already repeats on its own. */
object Leftovers {

    data class Item(val text: String, val extra: Boolean = false, val minute: Int = -1)

    fun pending(prefs: PlusPrefs): List<Item> {
        val today = DayPlans.today(prefs)
        if (prefs.leftoversClosedDay == today.day) return emptyList()
        val day = DayPlans.dayKey(prefs, -1)
        val yesterday = DayPlans.get(prefs, day)
        val tasks = yesterday.written.filter { !it.done }.map { Item(it.text.trim(), minute = it.minute) } +
            yesterday.extrasWritten.filter { !it.done }.map { Item(it.text.trim(), extra = true, minute = it.minute) }
        val planned = (today.written + today.extrasWritten).map { it.text.trim().lowercase() }.toSet()
        return tasks.distinctBy { it.text.lowercase() }.filter { it.text.lowercase() !in planned }
    }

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
