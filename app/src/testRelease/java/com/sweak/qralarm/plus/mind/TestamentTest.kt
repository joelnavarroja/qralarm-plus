package com.sweak.qralarm.plus.mind

import com.sweak.qralarm.plus.PlusPrefs
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TestamentTest {
    @Test fun nextYearKeepsTheOriginalDraftAndHistory() {
        val prefs = mockk<PlusPrefs> {
            every { creedJson } returns Json.encodeToString(listOf(
                CreedEntry("testament", "primera", 1, 2026), CreedEntry("testament", "segunda", 2, 2026)
            ))
        }
        assertEquals(2027, Creed.testamentYear(2026))
        assertEquals(2028, Creed.testamentYear(2027))
        assertEquals("segunda", Creed.current(prefs, CreedPart.TESTAMENT, 2026))
        assertEquals(2, Creed.versions(prefs, CreedPart.TESTAMENT, 2026).size)
        assertEquals("", Creed.current(prefs, CreedPart.TESTAMENT, 2027))
    }
}
