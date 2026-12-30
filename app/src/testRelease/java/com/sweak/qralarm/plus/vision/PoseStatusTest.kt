package com.sweak.qralarm.plus.vision

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class PoseStatusTest {

    @Test
    fun `green or yellow only when it would count`() {
        assertThat(PoseStatus.of(null, 0.0)).isEqualTo(PoseStatus.LOOKING)
        assertThat(PoseStatus.of("up", 0.9)).isEqualTo(PoseStatus.UP)
        assertThat(PoseStatus.of("down", 0.5)).isEqualTo(PoseStatus.DOWN)
        assertThat(PoseStatus.of("down", 0.4)).isEqualTo(PoseStatus.UNSURE)
        assertThat(PoseStatus.of("none", 0.99)).isEqualTo(PoseStatus.LOST)
    }
}
