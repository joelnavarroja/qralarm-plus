package com.sweak.qralarm.plus.scan

import com.sweak.qralarm.core.domain.alarm.ScanSequence
import com.sweak.qralarm.core.domain.alarm.ScanSequence.Result.*
import com.sweak.qralarm.plus.PlusPrefs
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ScanSequenceTest {
    private val prefs = mockk<PlusPrefs> {
        every { travelling } returns false
        every { chain(17) } returns Json.encodeToString(listOf(
            SavedCode("qr", "Baño"), SavedCode("84123", "Café"), SavedCode("key", "Salida")
        ))
    }

    @Test fun orderIsRequiredAndRepeatedFramesCannotAdvance() {
        val scan = CodeBook.route(prefs, 17, "qr", null)
        assertEquals(WRONG, scan.accept("84123"))
        assertEquals(NEXT, scan.accept("qr"))
        assertEquals("2 de 3 · Café", scan.title)
        assertEquals(REPEATED, scan.accept("qr"))
        assertEquals(WRONG, scan.accept("key"))
        assertEquals(NEXT, scan.accept("84123"))
        assertEquals(COMPLETE, scan.accept("key"))
        assertEquals("qr", CodeBook.route(prefs, 17, "qr", null).current)
    }

    @Test fun travelTemporarilyReplacesAllStops() {
        every { prefs.travelling } returns true
        every { prefs.travelCode } returns "local"
        val scan = CodeBook.route(prefs, 17, "qr", null)
        assertTrue(scan.travel)
        assertEquals(WRONG, scan.accept("qr"))
        assertEquals(COMPLETE, scan.accept("local"))
        every { prefs.travelCode } returns null
        assertEquals(COMPLETE, CodeBook.route(prefs, 17, "qr", null).accept("hotel"))
        every { prefs.travelling } returns false
        assertEquals(3, CodeBook.route(prefs, 17, "qr", null).values.size)
    }

    @Test fun changedAssignmentsNeverAskForOldStops() {
        val scan = CodeBook.route(prefs, 17, "new", null)
        assertEquals(WRONG, scan.accept("qr"))
        assertEquals(COMPLETE, scan.accept("new"))
        assertEquals(COMPLETE, CodeBook.route(prefs, 17, null, null).accept("any"))
        every { prefs.chain(17) } returns "damaged"
        assertEquals(COMPLETE, CodeBook.route(prefs, 17, "qr", null).accept("qr"))
    }
}
