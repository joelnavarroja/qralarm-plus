package com.sweak.qralarm.plus.wake

/**
 * How long the challenges stay silent. Two clocks run side by side: the time earned (silences and
 * finished challenges, which add up) and the time lent while doing something (a rep, scanning, a
 * meditation), which never adds up and can be taken back when it ends.
 */
internal class QuietTime {
    private var earnedUntil = 0L
    private var lentUntil = 0L

    val until: Long get() = maxOf(earnedUntil, lentUntil)

    fun left(now: Long): Long = (until - now).coerceAtLeast(0)

    /** At least [ms] of silence from now. */
    fun lend(ms: Long, now: Long) {
        lentUntil = maxOf(lentUntil, now + ms)
    }

    /** What was being done is over: only the earned time stays. */
    fun endLoan() {
        lentUntil = 0L
    }

    /** [ms] more, on top of the silence there already is. */
    fun earn(ms: Long, now: Long) {
        earnedUntil = maxOf(until, now) + ms
    }

    fun clear() {
        earnedUntil = 0L
        lentUntil = 0L
    }
}
