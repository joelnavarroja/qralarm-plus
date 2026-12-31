package com.sweak.qralarm.plus.plan

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class StepLineTest {

    private val goal = Goal(text = "Informe", steps = listOf(SubStep("a", "Índice"), SubStep("b", "Borrador"), SubStep("c", "Enviar")))

    @Test
    fun `the line of the next step says which one it is`() {
        assertThat(goal.nextStepLine).isEqualTo("paso 1 de 3: Índice")
        assertThat(goal.withStep("a", true).nextStepLine).isEqualTo("paso 2 de 3: Borrador")
    }

    @Test
    fun `a step ticked out of order leaves the first one undone as the next`() {
        assertThat(goal.withStep("b", true).nextStepLine).isEqualTo("paso 1 de 3: Índice")
    }

    @Test
    fun `a ticked step keeps its position`() {
        assertThat(goal.withStep("b", true).stepPosition("b")).isEqualTo("paso 2 de 3")
    }

    @Test
    fun `without a step left there is no line`() {
        assertThat(listOf("a", "b", "c").fold(goal) { g, id -> g.withStep(id, true) }.nextStepLine).isNull()
        assertThat(Goal(text = "Llamar").nextStepLine).isNull()
    }
}
