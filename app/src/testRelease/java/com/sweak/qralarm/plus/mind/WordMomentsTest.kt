package com.sweak.qralarm.plus.mind

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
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
import org.junit.Before
import org.junit.Test

class WordMomentsTest {

    private var marks = emptySet<String>()
    private val prefs = mockk<PlusPrefs>()
    private val water = WordItem(id = 7, area = "", text = "Agua", minute = 480, times = listOf(480, 840, 1260))
    private val once = WordItem(id = 8, area = "", text = "Leer")

    @Before
    fun setUp() {
        every { prefs.wordDone } answers { marks }
        every { prefs.wordDone = any() } answers { marks = firstArg() }
        mockkObject(DayPlans)
        every { DayPlans.dayKey(any(), 0) } returns "2026-12-23"
        every { DayPlans.dayKey(any(), -400) } returns "2025-11-18"
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `is kept only when every moment is done`() {
        Word.toggleMoment(prefs, water, 2)
        Word.toggleMoment(prefs, water, 0)
        assertThat(Word.isDone(prefs, water)).isFalse()
        assertThat(Word.momentsDone(prefs, water)).isEqualTo(2)
        Word.toggleMoment(prefs, water, 1)
        assertThat("2026-12-23/7" in marks).isTrue()
    }

    @Test
    fun `unticking one moment keeps the others`() {
        repeat(3) { Word.toggle(prefs, water) }
        assertThat(Word.isDone(prefs, water)).isTrue()
        Word.toggleMoment(prefs, water, 1)
        assertThat(Word.isDone(prefs, water)).isFalse()
        assertThat(Word.momentsDone(prefs, water)).isEqualTo(2)
    }

    @Test
    fun `the circle clears a finished one`() {
        repeat(4) { Word.toggle(prefs, water) }
        assertThat(marks).isEmpty()
    }

    @Test
    fun `once a day works as before`() {
        Word.toggle(prefs, once)
        assertThat(marks).isEqualTo(setOf("2026-12-23/8"))
        Word.toggle(prefs, once)
        assertThat(marks).isEmpty()
    }

    @Test
    fun `commitments saved before still load`() {
        every { prefs.wordJson } returns """[{"id":8,"area":"","text":"Leer","minute":-1,"minimum":"","weekly":false}]"""
        assertThat(Word.items(prefs)).containsExactly(once)
    }
}
