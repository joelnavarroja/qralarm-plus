package com.sweak.qralarm.plus.scan

import com.sweak.qralarm.core.domain.alarm.Code
import com.sweak.qralarm.core.domain.alarm.CodePolicy
import com.sweak.qralarm.core.domain.fixture.alarm
import org.junit.After
import org.junit.Before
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

    @Before fun init() = CodeBook.install(prefs)

    @After fun reset() {
        CodePolicy.travelOverride = { null }
        CodePolicy.legacyCodes = { _, _ -> emptyList() }
        CodePolicy.retainSavedCodes = false
    }

    private fun route(value: String?) = alarm(assignedCode = value?.let { Code(1, it, null) }).let {
        CodePolicy.sequence(it.copy(additionalCodes = CodePolicy.legacyCodes(17, it.assignedCode)))
    }

    @Test fun orderIsRequiredAndRepeatedFramesCannotAdvance() {
        val scan = route("qr")
        assertEquals(WRONG, scan.accept("84123"))
        assertEquals(NEXT, scan.accept("qr"))
        assertEquals("2 de 3 · Café", scan.title)
        assertEquals(REPEATED, scan.accept("qr"))
        assertEquals(WRONG, scan.accept("key"))
        assertEquals(NEXT, scan.accept("84123"))
        assertEquals(COMPLETE, scan.accept("key"))
        assertEquals("qr", route("qr").current)
    }

    @Test fun travelTemporarilyReplacesAllStops() {
        every { prefs.travelling } returns true
        every { prefs.travelCode } returns "local"
        val scan = route("qr")
        assertTrue(scan.travel)
        assertEquals(WRONG, scan.accept("qr"))
        assertEquals(COMPLETE, scan.accept("local"))
        every { prefs.travelCode } returns null
        assertEquals(COMPLETE, route("qr").accept("hotel"))
        every { prefs.travelling } returns false
        assertEquals(3, route("qr").values.size)
    }

    @Test fun changedAssignmentsNeverAskForOldStops() {
        val scan = route("new")
        assertEquals(WRONG, scan.accept("qr"))
        assertEquals(COMPLETE, scan.accept("new"))
        assertEquals(COMPLETE, route(null).accept("any"))
        every { prefs.chain(17) } returns "damaged"
        assertEquals(COMPLETE, route("qr").accept("qr"))
    }
}
