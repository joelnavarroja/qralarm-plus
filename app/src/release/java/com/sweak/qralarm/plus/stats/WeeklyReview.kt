package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** One goal for a week, ticked when it is done. */
class WeekGoal(val text: String, val done: Boolean = false)

/**
 * The Sunday review: what went well, what held you back, what you change, and the 3 goals of the
 * week. Kept for good, so the next review starts by looking at last week's goals.
 */
class Review(
    /** Monday of the week the goals are for: "yyyy-MM-dd". */
    val week: String,
    val wentWell: String,
    val heldBack: String,
    val change: String,
    val goals: List<WeekGoal>,
    val at: Long,
    /** How the week felt, 1..5 (0 = not given). */
    val score: Int = 0,
    /** What you give yourself if the week's goals are all done. */
    val treat: String = ""
) {
    fun withGoals(goals: List<WeekGoal>) = Review(week, wentWell, heldBack, change, goals, at, score, treat)
    val allDone: Boolean get() = goals.isNotEmpty() && goals.all { it.done }
}

object WeeklyReview {

    private val format get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** Monday of this week, or of the next one on Sunday (a Sunday review plans the coming week). */
    fun planningWeek(now: Long = System.currentTimeMillis()): String {
        val calendar = Calendar.getInstance().apply { timeInMillis = now }
        if (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) calendar.add(Calendar.DAY_OF_YEAR, 1)
        return monday(calendar)
    }

    /** Monday of the week running now. */
    fun thisWeek(now: Long = System.currentTimeMillis()): String =
        monday(Calendar.getInstance().apply { timeInMillis = now })

    private fun monday(calendar: Calendar): String {
        val c = calendar.clone() as Calendar
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) c.add(Calendar.DAY_OF_YEAR, -1)
        return format.format(c.time)
    }

    fun all(prefs: PlusPrefs): List<Review> = runCatching {
        val array = JSONArray(prefs.weeklyReviewsJson ?: "[]")
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val goals = o.optJSONArray("goals") ?: JSONArray()
            Review(
                week = o.getString("week"),
                wentWell = o.optString("well"),
                heldBack = o.optString("held"),
                change = o.optString("change"),
                goals = (0 until goals.length()).map { j ->
                    val g = goals.getJSONObject(j)
                    WeekGoal(g.getString("text"), g.optBoolean("done"))
                },
                at = o.optLong("at"),
                score = o.optInt("score"),
                treat = o.optString("treat")
            )
        }.sortedBy { it.week }
    }.getOrDefault(emptyList())

    private fun save(prefs: PlusPrefs, reviews: List<Review>) {
        prefs.weeklyReviewsJson = JSONArray().apply {
            reviews.sortedBy { it.week }.takeLast(104).forEach { r ->
                put(
                    JSONObject()
                        .put("week", r.week).put("well", r.wentWell).put("held", r.heldBack).put("change", r.change).put("at", r.at)
                        .put("score", r.score).put("treat", r.treat)
                        .put("goals", JSONArray().apply { r.goals.forEach { put(JSONObject().put("text", it.text).put("done", it.done)) } })
                )
            }
        }.toString()
    }

    /** Saves (or replaces) the review for [Review.week]. */
    fun put(prefs: PlusPrefs, review: Review) = save(prefs, all(prefs).filter { it.week != review.week } + review)

    /** The review whose goals are the ones of this week (written last Sunday or during the week). */
    fun current(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Review? {
        val week = thisWeek(now)
        return all(prefs).lastOrNull { it.week == week }
    }

    /** The review already done for the week being planned now, if any. */
    fun planned(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Review? {
        val week = planningWeek(now)
        return all(prefs).lastOrNull { it.week == week }
    }

    /** The previous review before the one being planned: its goals are looked back at. */
    fun previous(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Review? {
        val week = planningWeek(now)
        return all(prefs).lastOrNull { it.week < week }
    }

    fun toggleGoal(prefs: PlusPrefs, week: String, index: Int) {
        val review = all(prefs).firstOrNull { it.week == week } ?: return
        put(prefs, review.withGoals(review.goals.mapIndexed { i, g -> if (i == index) WeekGoal(g.text, !g.done) else g }))
    }

    /** Weeks in a row (ending this one or the last) with a review done. */
    fun streak(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Int {
        val weeks = all(prefs).map { it.week }.toSet()
        val c = Calendar.getInstance().apply { timeInMillis = now }
        if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) c.add(Calendar.DAY_OF_YEAR, 1)
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) c.add(Calendar.DAY_OF_YEAR, -1)
        if (format.format(c.time) !in weeks) c.add(Calendar.DAY_OF_YEAR, -7)
        var n = 0
        while (format.format(c.time) in weeks) { n++; c.add(Calendar.DAY_OF_YEAR, -7) }
        return n
    }

    /** "8 de diciembre" for a week key. */
    fun weekLabel(week: String): String = runCatching {
        "semana del " + SimpleDateFormat("d 'de' MMMM", Locale("es", "ES")).format(format.parse(week)!!)
    }.getOrDefault(week)
}
