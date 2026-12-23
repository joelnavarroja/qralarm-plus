package com.sweak.qralarm.plus.plan

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.mind.Word
import com.sweak.qralarm.plus.mind.WordItem
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Before
import org.junit.Test

class LeftoversTest {

    private val prefs = mockk<PlusPrefs>()
    private var today = DayPlan("2026-12-23")
    private val old = 1_700_000_000_000L

    @Before
    fun setUp() {
        mockkObject(DayPlans, Word)
        every { prefs.leftoversClosedDay } returns ""
        every { prefs.wordWinsSince } returns "2026-01-01"
        every { prefs.wordDone } returns setOf("2026-12-22/${old + 1}")
        every { DayPlans.dayKey(any(), -1) } returns "2026-12-22"
        every { DayPlans.today(any()) } answers { today }
        every { DayPlans.get(any(), "2026-12-22") } returns DayPlan(
            "2026-12-22", goals = listOf(Goal(text = "Informe"), Goal(text = "Gym", done = true)), extras = listOf(Goal(text = "Llamar"))
        )
        every { Word.items(any()) } returns listOf(
            WordItem(old, "", "Leer"), WordItem(old + 1, "", "Agua"), WordItem(old + 2, "", "Leer un libro", weekly = true)
        )
    }

    @After
    fun tearDown() = unmockkAll()

    private fun texts() = Leftovers.pending(prefs).map { it.text }

    @Test
    fun `offers what was not done, never the weekly commitments`() =
        assertThat(texts()).containsExactly("Informe", "Llamar", "Leer (de ayer)")

    @Test
    fun `an extra is still an extra`() =
        assertThat(Leftovers.pending(prefs).filter { it.extra }.map { it.text }).containsExactly("Llamar")

    @Test
    fun `what is already in today's plan is not offered again`() {
        today = DayPlan("2026-12-23", goals = listOf(Goal(text = "informe")), extras = listOf(Goal(text = "Leer (de ayer)")))
        assertThat(texts()).containsExactly("Llamar")
    }

    @Test
    fun `let go for today`() {
        every { prefs.leftoversClosedDay } returns "2026-12-23"
        assertThat(texts()).isEmpty()
    }
}
