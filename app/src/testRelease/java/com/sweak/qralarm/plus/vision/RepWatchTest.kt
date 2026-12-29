package com.sweak.qralarm.plus.vision

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class RepWatchTest {
    private fun answer(choice: String, confidence: Double = 0.9) = VisionAi.Answer(choice, confidence, 100, 900, "test")

    /** Push-ups of [rep] ms from 2 s on: a third up, a third down and, in between, unclear photos. */
    private fun poseAt(ms: Long, rep: Long, reps: Int): VisionAi.Answer {
        val t = ms - 2_000
        if (t < 0 || t >= rep * reps) return answer("up")
        return when ((t % rep).toDouble() / rep) {
            in 0.0..0.17, in 0.83..1.0 -> answer("up")
            in 0.33..0.67 -> answer("down")
            else -> answer("none", 0.4)
        }
    }

    private suspend fun TestScope.count(rep: Long, latency: () -> Long): Int {
        var reps = 0
        val start = currentTime
        val end = start + 2_000 + rep * 20 + 6_000
        watchReps(
            AiExercise.PUSHUPS,
            clock = { currentTime },
            frame = { delay(33); currentTime.toString().toByteArray() },
            ask = { delay(latency()); poseAt(String(it).toLong() - start, rep, 20) }
        ) { _, counted, _ ->
            if (counted) reps++
            currentTime < end
        }
        return reps
    }

    @Test fun twentyPushupsCountAsTwenty() = runTest {
        for (rep in listOf(1_500L, 1_800L, 2_200L, 3_000L)) {
            val random = Random(rep)
            assertEquals("una cada $rep ms", 20, count(rep) { random.nextLong(500, 1_100) })
        }
    }

    @Test fun aFewFailedRequestsDoNotEndTheChallenge() = runTest {
        var asked = 0
        var answers = 0
        watchReps(AiExercise.PUSHUPS, { currentTime }, { delay(33); ByteArray(0) }, {
            if (++asked in 2..4) throw VisionAi.AiError(500, "") else answer("up")
        }) { _, _, _ -> ++answers < 5 }
        assertEquals(5, answers)
    }

    @Test fun noBalanceEndsItAtOnce() = runTest {
        var asked = 0
        val error = runCatching {
            watchReps(AiExercise.PUSHUPS, { currentTime }, { delay(33); ByteArray(0) }, {
                asked++
                throw VisionAi.AiError(402, "")
            }) { _, _, _ -> true }
        }.exceptionOrNull()
        assertEquals(402, (error as VisionAi.AiError).code)
        assertTrue(asked <= 2)
    }

    @Test fun phoneOnItsSideTurnsPhotoAndText() {
        assertEquals(listOf(0, 3, 2, 1, 0), listOf(0, 90, 180, 270, 359).map(::surfaceRotation))
        assertEquals(listOf(0f, 90f, 180f, -90f), listOf(0, 1, 2, 3).map(::textDegrees))
    }
}
