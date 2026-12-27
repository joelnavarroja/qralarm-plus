package com.sweak.qralarm.plus.stats

import org.junit.Assert.*
import org.junit.Test

class ReasonsTest {
    @Test fun countsCasesByAreaNotChipsOrUnrelatedSuccesses() {
        val days = mapOf("a" to listOf(Miss("goal:1", "Informe"), Miss("word:2", "Agua"), Miss("win:NIGHT_ROUTINE", "Noche")),
            "b" to listOf(Miss("goal:1", "Informe"), Miss("win:WAKE", "Otra vez")))
        val notes = listOf(
            DayReason("a", "goal:1", "Informe", true, "Sin tiempo|Mal planificado"),
            DayReason("b", "goal:1", "Informe", true, decision = "Mañana"),
            DayReason("a", "word:2", "Agua", false, "Tenía ganas"),
            DayReason("a", "win:NIGHT_ROUTINE", "Noche", true, detail = "Llegué tarde"),
            DayReason("c", "win:WAKE", "Otra vez", true, "Otra semana")
        )
        val result = Reasons.patterns(days, notes).associateBy { it.area }
        assertEquals(4, result.size)
        assertEquals(2, result.getValue("Tareas").count)
        assertEquals(1, result.getValue("Tareas").explained)
        assertEquals(2, result.getValue("Tareas").causes.size)
        assertEquals(0, result.getValue("Despertar").explained)
        assertEquals(0, result.getValue("Palabra dada").explained)
        assertEquals("Llegué tarde", result.getValue("Rutina de noche").causes.single().first)
    }
}
