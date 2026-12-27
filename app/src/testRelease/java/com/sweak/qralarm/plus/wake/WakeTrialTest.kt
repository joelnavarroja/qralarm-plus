package com.sweak.qralarm.plus.wake

import com.sweak.qralarm.plus.stats.Morning
import org.junit.Assert.*
import org.junit.Test

class WakeTrialTest {
    @Test fun onlyUsesRealDismissalsAndDoesNotInventMissingStartTimes() {
        val log = listOf(
            Morning(1, 2000),
            Morning(3000, 4000, routineStarted = 34000, trialChecked = true, trialTechnicalIssue = true, trialResponse = "local"),
            Morning(4000, 5000, routineStarted = 65000, rerangAt = 8000, trialChecked = true),
            Morning(5000, 6000, recovered = true),
            Morning(6000),
            Morning(7000, 8000),
            Morning(8000, 9000)
        )
        val result = WakeTrial.summary(log, 3000, 8000)
        assertEquals(3, result.mornings)
        assertEquals(1, result.rerings)
        assertEquals(45L, result.median)
        assertEquals(1, result.technical)
        assertEquals(1, result.responses)
        assertEquals(2, result.checks)
        assertNull(WakeTrial.summary(log, 1, 3000).median)
    }

    @Test fun oneWeekOrEarlierStop() {
        val now = 1800000000000L
        assertEquals(WakeTrial.offset(now, 7), WakeTrial.end(now, 0))
        assertEquals(now + 1000, WakeTrial.end(now, now + 1000))
        assertTrue(WakeTrial.accepted("wearing", 0.9))
        assertFalse(WakeTrial.accepted("wearing", 0.5))
        assertFalse(WakeTrial.accepted("other", 0.99))
    }
}
