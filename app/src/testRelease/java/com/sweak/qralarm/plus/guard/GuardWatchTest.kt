package com.sweak.qralarm.plus.guard

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardWatchTest {

    private val hour = 3_600_000L
    private val minute = 60_000L
    private val alarm = 1_000 * hour

    @Test
    fun `looks ten minutes before the bedtime heads-up`() {
        val bedtime = alarm - 8 * hour
        assertEquals(bedtime - 40 * minute, GuardWatch.checkAt(alarm, bedtime, 30))
        assertEquals(bedtime - 10 * minute, GuardWatch.checkAt(alarm, bedtime, 0))
    }

    @Test
    fun `without a bedtime that night it counts eight hours back`() {
        val expected = alarm - 8 * hour - 40 * minute
        assertEquals(expected, GuardWatch.checkAt(alarm, 0L, 30))
        assertEquals(expected, GuardWatch.checkAt(alarm, alarm + 10 * hour, 30))
        assertEquals(expected, GuardWatch.checkAt(alarm, alarm - 20 * hour, 30))
    }

    @Test
    fun `the diary says whether it is still listed and what Android gives as the reason`() {
        val forced = GuardWatch.exitLabel(ApplicationExitInfo.REASON_USER_REQUESTED)
        val text = GuardWatch.lossText(alarm, false, listOf(alarm + minute to forced))
        assertTrue(text, "ya no está en Accesibilidad" in text && "forzar detención" in text)
        val none = GuardWatch.lossText(alarm, true, emptyList())
        assertTrue(none, "sigue en Accesibilidad pero no conecta" in none && "Android no da motivo" in none)
    }

    @Test
    fun `switched off with the app running`() {
        assertTrue("quitaron" in GuardWatch.unboundText(false, true))
        assertTrue("con Ajustes abierto" in GuardWatch.unboundText(false, true))
        assertFalse("quitaron" in GuardWatch.unboundText(true, false))
    }
}
