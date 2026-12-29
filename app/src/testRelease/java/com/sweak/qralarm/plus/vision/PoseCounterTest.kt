package com.sweak.qralarm.plus.vision

import org.junit.Assert.*
import org.junit.Test

class PoseCounterTest {
    private val detector = PoseCounter()

    @Test fun foldsNeedAnUprightStartAndAFullReturn() {
        val fold = PoseCounter(requireUpright = true)
        val poses = listOf("down", "up", "down", "down", "up", "up", "down", "up",
            "none", "down", "up")
        val counted = poses.mapIndexed { index, pose -> fold.sample(pose, 0.9, index * 800L) }
        assertEquals(listOf(4, 7), counted.indices.filter { counted[it] })
    }

    @Test fun requiresDistinctDownAndUp() {
        assertFalse(detector.sample("up", 1.0, 0))
        assertFalse(detector.sample("down", 0.9, 800))
        assertFalse(detector.sample("down", 0.9, 1500))
        assertTrue(detector.sample("up", 0.9, 2400))
        assertFalse(detector.sample("up", 0.9, 3000))
    }

    @Test fun aBlurHalfwayKeepsTheRep() {
        detector.sample("down", 0.9, 0)
        assertFalse(detector.sample("none", 0.9, 350))
        assertFalse(detector.sample("up", 0.3, 700))
        assertTrue(detector.sample("up", 0.9, 1050))
    }

    @Test fun hesitationIsNotTwoReps() {
        detector.sample("down", 0.9, 0)
        assertTrue(detector.sample("up", 0.9, 400))
        detector.sample("down", 0.9, 600)
        assertFalse(detector.sample("up", 0.9, 900))
    }

    @Test fun noPartialOrUncertainReps() {
        detector.sample("down", 0.9, 0)
        detector.sample("none", 0.9, 800)
        assertFalse(detector.sample("up", 0.9, 1600))
        detector.sample("down", 0.2, 2000)
        assertFalse(detector.sample("up", 0.9, 2800))
        detector.sample("down", 0.9, 3000)
        assertFalse(detector.sample("up", 0.9, 12000))
    }
}
