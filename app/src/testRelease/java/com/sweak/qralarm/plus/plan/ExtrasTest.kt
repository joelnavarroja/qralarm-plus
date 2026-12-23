package com.sweak.qralarm.plus.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isSameInstanceAs
import assertk.assertions.isTrue
import org.junit.Test

class ExtrasTest {

    private fun goals(vararg texts: String) = texts.map { Goal(text = it) }

    @Test
    fun `the tasks of a day are its goals and then its extras`() {
        val plan = DayPlan("2026-12-23", goals = goals("Informe", ""), extras = goals("Llamar"))
        assertThat(plan.tasks.map { it.text }).containsExactly("Informe", "Llamar")
        assertThat(plan.isExtra(plan.extras[0].id)).isTrue()
        assertThat(plan.isExtra(plan.goals[0].id)).isFalse()
    }

    @Test
    fun `an undone extra goes to tomorrow as an extra, with its time`() {
        val today = DayPlan("2026-12-23", goals = goals("Informe"), extras = listOf(Goal(text = "Llamar", minute = 600), Goal(text = "Hecha", done = true)))
        val out = DayPlans.carried(today, DayPlan("2026-12-24"))
        assertThat(out.written.map { it.text }).containsExactly("Informe")
        assertThat(out.extrasWritten.map { it.text to it.minute }).containsExactly("Llamar" to 600)
    }

    @Test
    fun `two tasks at the same time wait their turn`() {
        val plan = DayPlan("2026-12-23", goals = listOf(Goal(text = "A", minute = 600, done = true)), extras = listOf(Goal(text = "B", minute = 600), Goal(text = "C", minute = 660)))
        assertThat(plan.tasks.map { plan.turn(it) }).containsExactly(0, 1, 0)
    }

    @Test
    fun `goals without room go among the extras`() {
        val out = DayPlans.carried(DayPlan("2026-12-23", goals = goals("A", "B")), DayPlan("2026-12-24", goals = goals("1", "2")))
        assertThat(out.written.map { it.text }).containsExactly("1", "2", "A")
        assertThat(out.extrasWritten.map { it.text }).containsExactly("B")
    }

    @Test
    fun `never more extras than fit, nor twice the same`() {
        val full = DayPlan("2026-12-24", extras = List(DayPlans.MAX_EXTRAS - 1) { Goal(text = "e$it") })
        val out = DayPlans.carried(DayPlan("2026-12-23", extras = goals("E0", "x", "y")), full)
        assertThat(out.extrasWritten.size).isEqualTo(DayPlans.MAX_EXTRAS)
        assertThat(out.extrasWritten.last().text).isEqualTo("x")
        assertThat(DayPlans.carried(DayPlan("2026-12-23", extras = goals("e0")), full)).isSameInstanceAs(full)
    }
}
