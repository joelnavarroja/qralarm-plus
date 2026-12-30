package com.sweak.qralarm.plus.stats

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.plan.DayPlans
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Test

class AlmostTest {

    @After
    fun tearDown() = unmockkAll()

    private fun win(done: Boolean) = Win(WinKind.WAKE, applies = true, done = done, detail = "")
    private fun goals(done: Int, of: Int, marked: Boolean = true) =
        Win(WinKind.GOALS, applies = true, done = done == of, detail = "", parts = of, partsDone = done, marked = marked)

    @Test
    fun `only with one single thing missing out of several`() {
        assertThat(goals(2, 3).almost).isTrue()
        assertThat(goals(1, 3).canBeAlmost).isFalse()
        assertThat(goals(0, 1).canBeAlmost).isFalse()
        assertThat(goals(3, 3).almost).isFalse()
        assertThat(goals(2, 3, marked = false).almost).isFalse()
    }

    @Test
    fun `half a win tips a day that was half won`() {
        val close = listOf(win(true), win(true), win(false), goals(2, 3))
        assertThat(DayWins("d", close).won).isTrue()
        assertThat(DayWins("d", close.dropLast(1) + goals(2, 3, marked = false)).won).isFalse()
    }

    @Test
    fun `half wins alone do not win a day`() =
        assertThat(DayWins("d", listOf(goals(2, 3), goals(1, 2))).won).isFalse()

    @Test
    fun `what is needed always wins the day, and one less does not`() {
        for (whole in 0..5) for (almost in 0..2) for (missing in 0..5) {
            val base = List(whole) { win(true) } + List(almost) { goals(2, 3) }
            val day = DayWins("d", base + List(missing) { win(false) })
            val needed = day.needed
            if (day.possible == 0 || needed > missing) continue
            fun with(n: Int) = DayWins("d", base + List(n) { win(true) } + List(missing - n) { win(false) }).won
            assertThat(with(needed)).isTrue()
            if (needed > 0) assertThat(with(needed - 1)).isFalse()
        }
    }

    @Test
    fun `marking and taking it back`() {
        var marks = setOf("2025-01-01/GOALS")
        val prefs = mockk<PlusPrefs>()
        every { prefs.almostWins } answers { marks }
        every { prefs.almostWins = any() } answers { marks = firstArg() }
        mockkObject(DayPlans)
        every { DayPlans.dayKey(any(), any()) } returns "2025-11-18"
        Wins.setAlmost(prefs, "2026-12-30", WinKind.WORD, true)
        assertThat(marks).isEqualTo(setOf("2026-12-30/WORD"))
        Wins.setAlmost(prefs, "2026-12-30", WinKind.WORD, false)
        assertThat(marks).isEqualTo(emptySet())
    }
}
