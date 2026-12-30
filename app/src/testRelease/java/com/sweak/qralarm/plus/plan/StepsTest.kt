package com.sweak.qralarm.plus.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import kotlinx.serialization.json.Json
import org.junit.Test

class StepsTest {

    private val goal = Goal(text = "Informe", steps = listOf(SubStep("a", "Abrir el documento"), SubStep("b", "Escribir el índice")))

    @Test
    fun `the last step finishes the goal and unticking one reopens it`() {
        val first = goal.withStep("a", true)
        assertThat(first.done).isFalse()
        assertThat(first.nextStep?.id).isEqualTo("b")
        val all = first.withStep("b", true)
        assertThat(all.done).isTrue()
        assertThat(all.nextStep).isNull()
        assertThat(all.withStep("a", false).done).isFalse()
    }

    @Test
    fun `what is carried to another day keeps its steps and what was done of them`() {
        val from = DayPlan("2026-12-29", goals = listOf(goal.withStep("a", true)))
        val moved = DayPlans.carried(from, DayPlan("2026-12-30")).written.single()
        assertThat(moved.steps.map { it.done }).containsExactly(true, false)
        assertThat(moved.missed).isTrue()
        assertThat(DayPlans.again(from, " informe ", -1).steps.size).isEqualTo(2)
    }

    @Test
    fun `reworded, it starts again without steps`() =
        assertThat(DayPlans.again(DayPlan("2026-12-29", goals = listOf(goal)), "Solo el índice", -1).steps).isEmpty()

    @Test
    fun `plans saved before there were steps still open`() {
        val old = Json.decodeFromString<Goal>("""{"id":"1","text":"Informe","minute":540,"done":true}""")
        assertThat(old.steps).isEmpty()
        assertThat(old.missed).isFalse()
        assertThat(old.done).isTrue()
    }
}
