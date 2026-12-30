package com.sweak.qralarm.plus.routine

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class AwayStepTest {

    private val hour = 3_600_000L
    private val steps = listOf(RoutineStep(title = "Agua"), RoutineStep(title = "Ducha fría"), RoutineStep(title = "Desayuno"))

    @Test
    fun `the gym goes right before the shower, or last without one`() {
        val with = RoutineStore.withGym(steps)
        assertThat(with.map { it.title }).containsExactly("Agua", "Gimnasio", "Ducha fría", "Desayuno")
        assertThat(with[1].mode).isEqualTo(StepMode.AWAY)
        assertThat(RoutineStore.withGym(steps.take(1)).map { it.title }).containsExactly("Agua", "Gimnasio")
    }

    @Test
    fun `out at the gym the routine waits longer than at home`() {
        assertThat(resumeWindowMs(RoutineStore.gymStep())).isEqualTo(6 * hour)
        assertThat(resumeWindowMs(steps[0])).isEqualTo(3 * hour)
        assertThat(resumeWindowMs(null)).isEqualTo(3 * hour)
    }

    @Test
    fun `stopping on the last step is almost, before it is not`() {
        assertThat(stopIsAlmost(2, 3)).isTrue()
        assertThat(stopIsAlmost(1, 3)).isFalse()
        assertThat(stopIsAlmost(0, 1)).isFalse()
    }

    @Test
    fun `the squat phase follows the body and rests at the end`() {
        val seen = LinkedHashSet<SquatDetector.Phase>()
        var reps = 0
        val detector = SquatDetector { reps++ }
        var t = 0L
        fun push(up: Float, ms: Long) { repeat((ms / 20).toInt()) { detector.sample(up, t); t += 20; seen += detector.phase } }
        push(0f, 500); push(-2f, 400); push(2f, 800); push(-2f, 400); push(0f, 1_000)
        assertThat(reps).isEqualTo(1)
        assertThat(seen.toList()).containsExactly(SquatDetector.Phase.STILL, SquatDetector.Phase.DOWN, SquatDetector.Phase.UP)
        assertThat(detector.phase).isEqualTo(SquatDetector.Phase.STILL)
    }

    @Test
    fun `a stray tap on the way out does not skip the gym`() {
        val start = 1_800_000_000_000L
        assertThat(isGone(start, awayAt = 0, now = start + 60_000)).isFalse()
        assertThat(isGone(start, awayAt = start - 24 * hour, now = start + 60_000)).isFalse()
        assertThat(isGone(start, awayAt = start + 5_000, now = start + 60_000)).isTrue()
        assertThat(isGone(start, awayAt = 0, now = start + hour)).isTrue()
    }
}
