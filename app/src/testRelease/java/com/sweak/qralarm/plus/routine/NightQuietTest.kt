package com.sweak.qralarm.plus.routine

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.stats.Morning
import com.sweak.qralarm.plus.stats.WakeLog
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before
import org.junit.Test

class NightQuietTest {

    private val prefs = mockk<PlusPrefs>(relaxed = true)
    private val doneAt = 1_800_000_000_000L
    private var rang = doneAt - 14 * 3_600_000L

    @Before
    fun setUp() {
        mockkObject(NightRoutine, WakeLog)
        every { NightRoutine.doneTonight(any()) } returns true
        every { prefs.nightDoneAt } returns doneAt
        every { WakeLog.load(any()) } answers { listOf(Morning(ringAt = rang)) }
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `quiet from the night routine on`() = assertThat(NightRoutine.resting(prefs)).isTrue()

    @Test
    fun `an alarm before six ends the quiet`() {
        rang = doneAt + 6 * 3_600_000L
        assertThat(NightRoutine.resting(prefs)).isFalse()
    }

    @Test
    fun `not quiet while the routine is not done`() {
        every { NightRoutine.doneTonight(any()) } returns false
        assertThat(NightRoutine.resting(prefs)).isFalse()
    }
}
