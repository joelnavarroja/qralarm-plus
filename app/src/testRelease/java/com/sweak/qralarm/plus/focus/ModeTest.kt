package com.sweak.qralarm.plus.focus

import com.sweak.qralarm.plus.PlusPrefs
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

class ModeTest {
    private val gym = BlockSchedule(name = "Entrenar", trigger = BlockSchedule.MODE,
        launchApps = setOf("gym", "club"), packages = setOf("social"), durationMinutes = 60)
    private val study = gym.copy(id = "study", launchApps = emptySet(), packages = setOf("video"))
    private val now = 1_800_000_000_000L
    private val starts = mutableMapOf<String, Long>()
    private val prefs = mockk<PlusPrefs> {
        every { blockEnabled } returns true
        every { blockSchedules } returns listOf(gym, study)
        every { clockOffset } returns 100L
        every { modeStart(any()) } answers { starts[firstArg()] ?: 0L }
        every { startMode(any(), any()) } answers { starts[firstArg()] = secondArg() }
    }

    @Test fun opensOnceAndStaysActiveWhenChangingApps() {
        assertTrue(BlockSchedules.onOpen(prefs, "other", now).isEmpty())
        assertEquals(listOf(gym), BlockSchedules.onOpen(prefs, "gym", now))
        assertTrue(BlockSchedules.onOpen(prefs, "club", now + 5_000).isEmpty())
        assertTrue(BlockSchedules.onOpen(prefs, "other", now + 20_000).isEmpty())
        assertTrue(gym.exempts("gym"))
        assertFalse(study.exempts("gym"))
        assertNotNull(BlockSchedules.periodAt(gym, prefs, now + 3_599_999))
        assertNull(BlockSchedules.periodAt(gym, prefs, now + 3_600_000))
        assertEquals(listOf(gym), BlockSchedules.onOpen(prefs, "club", now + 3_600_001))
    }

    @Test fun manualAndAutomaticModesCanOverlapWithEachOtherAndHours() {
        assertTrue(BlockSchedules.startMode(prefs, study, now))
        assertTrue(BlockSchedules.startMode(prefs, gym, now + 60_000))
        val time = java.util.Calendar.getInstance().apply { timeInMillis = now + 100 }
        val minute = time.get(java.util.Calendar.HOUR_OF_DAY) * 60 + time.get(java.util.Calendar.MINUTE)
        val hours = BlockSchedule(startMinute = minute, endMinute = (minute + 10) % 1440)
        assertEquals(3, listOf(hours, gym, study).mapNotNull { BlockSchedules.periodAt(it, prefs, now + 120_000) }.size)
        assertNull(BlockSchedules.periodAt(study, prefs, now + 3_600_000))
        assertNotNull(BlockSchedules.periodAt(gym, prefs, now + 3_600_000))
        assertNull(BlockSchedules.startWithin(gym, prefs, now, 86_400_000))
    }

    @Test fun disabledModesAndOldSchedules() {
        assertFalse(BlockSchedules.startMode(prefs, gym.copy(enabled = false), now))
        every { prefs.blockEnabled } returns false
        assertTrue(BlockSchedules.onOpen(prefs, "gym", now).isEmpty())
        assertFalse(BlockSchedules.startMode(prefs, gym, now))
        val old = BlockSchedules.decode("""[{"id":"old","name":"Noche"}]""")!!.single()
        assertFalse(old.isMode)
        assertEquals(BlockSchedule.HOURS, old.trigger)
        assertEquals(listOf(gym, study), BlockSchedules.decode(BlockSchedules.encode(listOf(gym, study))))
    }
}
