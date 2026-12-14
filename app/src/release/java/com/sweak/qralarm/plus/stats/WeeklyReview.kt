package com.sweak.qralarm.plus.stats

import com.sweak.qralarm.plus.PlusPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * One goal for a week, ticked when it is done. A goal with a number ("Gym 4 veces", "7 roleplays")
 * is counted day by day ([count] of [target]) and done when it gets there: progress shows all week.
 */
class WeekGoal(val text: String, val done: Boolean = false, val target: Int = 0, val count: Int = 0) {
    val numeric: Boolean get() = target > 1
    /** 0..1, for the bars. */
    val fraction: Float get() = if (numeric) (count.toFloat() / target).coerceIn(0f, 1f) else if (done) 1f else 0f
    /** «3/7» for a counted goal, null for a yes/no one. */
    val tally: String? get() = if (numeric) "$count/$target" else null
}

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
                    val text = g.getString("text")
                    val target = if (g.has("target")) g.optInt("target") else guessTarget(text)
                    val count = g.optInt("count")
                    WeekGoal(text, if (target > 1) count >= target else g.optBoolean("done"), target, count)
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
                        .put("goals", JSONArray().apply {
                            r.goals.forEach { put(JSONObject().put("text", it.text).put("done", it.done).put("target", it.target).put("count", it.count)) }
                        })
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

    /** Ticks a yes/no goal; a counted one goes one up (or one down once it is done). */
    fun toggleGoal(prefs: PlusPrefs, week: String, index: Int) {
        val review = all(prefs).firstOrNull { it.week == week } ?: return
        val goal = review.goals.getOrNull(index) ?: return
        if (goal.numeric) return stepGoal(prefs, week, index, if (goal.done) -1 else 1)
        put(prefs, review.withGoals(review.goals.mapIndexed { i, g -> if (i == index) WeekGoal(g.text, !g.done) else g }))
    }

    /** A counted goal one step up or down (today's gym, one more roleplay…). */
    fun stepGoal(prefs: PlusPrefs, week: String, index: Int, delta: Int) {
        val review = all(prefs).firstOrNull { it.week == week } ?: return
        put(prefs, review.withGoals(review.goals.mapIndexed { i, g ->
            if (i != index || !g.numeric) g
            else (g.count + delta).coerceIn(0, 99).let { c -> WeekGoal(g.text, c >= g.target, g.target, c) }
        }))
    }

    /** The number in a goal ("Gym 4 veces" → 4), when it reads as how many times: 2 to 50. */
    fun guessTarget(text: String): Int =
        Regex("""(?<![\d:.,])(\d{1,2})(?![\d:.,%€])(?!\s*(?:min|minutos|h\b|horas|seg|€|euros|kg|%))""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 2..50 } ?: 0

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
