package com.sweak.qralarm.plus.scan

import com.sweak.qralarm.core.data.alarm.AlarmsRepositoryImpl
import com.sweak.qralarm.core.domain.alarm.Code
import com.sweak.qralarm.core.domain.alarm.CodePolicy
import com.sweak.qralarm.core.domain.alarm.ScanSequence.Result.*
import com.sweak.qralarm.core.domain.fixture.alarm
import com.sweak.qralarm.core.storage.database.dao.AlarmsDao
import com.sweak.qralarm.core.storage.database.dao.CodesDao
import com.sweak.qralarm.core.storage.database.model.AlarmEntity
import com.sweak.qralarm.core.storage.database.model.CodeEntity
import io.mockk.*
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AlarmChainTest {
    @Test fun fullChainSurvivesRingingUpdatesCopyAndRenameWithoutPreferences() = runTest {
        val row = slot<AlarmEntity>()
        val alarms = mockk<AlarmsDao> {
            coEvery { upsertAlarm(capture(row)) } returns 17L
            every { getAlarm(any()) } answers { flowOf(row.captured) }
        }
        val codes = mockk<CodesDao> {
            coEvery { getCode(1) } returns CodeEntity(1, "qr", "Baño")
            coEvery { getCodeByValue("84123") } returns CodeEntity(2, "84123", "Cocina")
            coEvery { getCodeByValue("key") } returns null
        }
        val repo = AlarmsRepositoryImpl(alarms, codes)
        val alarm = alarm(assignedCode = Code(1, "qr", "Baño")).copy(
            alarmId = 17,
            additionalCodes = listOf(Code(2, "84123", "Antes"), Code(3, "key", null))
        )
        repo.addOrEditAlarm(alarm)
        repo.setAlarmRunning(17, true)
        val reloaded = requireNotNull(AlarmsRepositoryImpl(alarms, codes).getAlarm(17))
        assertTrue(reloaded.isAlarmRunning)
        for (target in listOf(reloaded, reloaded.copy(alarmId = 18))) {
            val scan = CodePolicy.sequence(target)
            assertEquals("1 de 3 · Baño", scan.title)
            assertEquals(NEXT, scan.accept("qr"))
            assertEquals("2 de 3 · Cocina", scan.title)
            assertEquals(REPEATED, scan.accept("qr"))
            assertEquals(WRONG, scan.accept("key"))
            assertEquals(NEXT, scan.accept("84123"))
            assertEquals(COMPLETE, scan.accept("key"))
        }
        repo.addOrEditAlarm(reloaded.copy(additionalCodes = emptyList()))
        assertEquals(COMPLETE, CodePolicy.sequence(repo.getAlarm(17)!!).accept("qr"))
    }
}
