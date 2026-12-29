package com.sweak.qralarm.plus.wake

import org.junit.Assert.assertEquals
import org.junit.Test

class QuietTimeTest {
    private val quiet = QuietTime()

    @Test fun everyFinishedChallengeAddsToWhatIsLeft() {
        quiet.earn(60_000, now = 0)
        quiet.earn(30_000, now = 20_000)
        assertEquals(70_000, quiet.left(20_000))
        quiet.earn(30_000, now = 25_000)
        assertEquals(95_000, quiet.left(25_000))
    }

    @Test fun ringingAgainStartsFromNow() {
        quiet.earn(30_000, now = 0)
        quiet.earn(30_000, now = 100_000)
        assertEquals(30_000, quiet.left(100_000))
    }

    @Test fun repsDoNotPileUpSilence() {
        repeat(10) { quiet.lend(12_000, now = it * 1_000L) }
        assertEquals(12_000, quiet.left(9_000))
    }

    @Test fun finishingAMeditationEarlyKeepsOnlyWhatWasEarned() {
        quiet.earn(60_000, now = 0)
        quiet.lend(240_000, now = 0)
        quiet.endLoan()
        quiet.earn(30_000, now = 10_000)
        assertEquals(80_000, quiet.left(10_000))
    }
}
