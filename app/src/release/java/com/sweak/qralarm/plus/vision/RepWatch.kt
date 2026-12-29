package com.sweak.qralarm.plus.vision

import android.content.Context
import android.view.OrientationEventListener
import android.view.Surface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Photos being asked about at once: the answer takes longer than half a push-up. */
private const val AT_ONCE = 4
private const val MAX_FAILURES = 5
private const val SLOWEST_MS = 1_500L

/**
 * Takes a photo every [AiExercise.everyMs] and asks about several at once, without waiting for
 * each answer: one at a time, whole push-ups went by between two photos. The answers are read in
 * the order the photos were taken. A few failed requests in a row are forgiven; a bad key or no
 * balance is not. Ends when [onAnswer] returns false.
 */
internal suspend fun watchReps(
    exercise: AiExercise,
    clock: () -> Long,
    frame: suspend () -> ByteArray,
    ask: suspend (ByteArray) -> VisionAi.Answer,
    onAnswer: (answer: VisionAi.Answer, counted: Boolean, counter: PoseCounter) -> Boolean
) = coroutineScope {
    val counter = PoseCounter(requireUpright = exercise == AiExercise.HAMSTRINGS)
    // One more is being awaited and another waits to get in.
    val queue = Channel<Pair<Long, Deferred<Result<VisionAi.Answer>>>>(AT_ONCE - 2)
    var every = exercise.everyMs
    launch {
        while (true) {
            val at = clock()
            val photo = frame()
            queue.send(at to async { attempt { ask(photo) } })
            delay((every - (clock() - at)).coerceAtLeast(0))
        }
    }
    var failures = 0
    for ((at, pending) in queue) {
        val result = pending.await()
        val answer = result.getOrNull()
        if (answer == null) {
            val error = result.exceptionOrNull()!!
            val code = (error as? VisionAi.AiError)?.code
            if (code in setOf(401, 402, 403) || ++failures >= MAX_FAILURES) throw error
            if (code == 429) every = (every * 2).coerceAtMost(SLOWEST_MS)
            continue
        }
        failures = 0
        if (!onAnswer(answer, counter.sample(answer.choice, answer.confidence, at), counter)) break
    }
    coroutineContext.cancelChildren()
}

private suspend fun attempt(block: suspend () -> VisionAi.Answer): Result<VisionAi.Answer> = try {
    Result.success(block())
} catch (e: TimeoutCancellationException) {
    Result.failure(e)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/**
 * Tells how the phone is really held ([Surface].ROTATION_*). The screens are locked to portrait, so
 * without this a phone lying on its side sends the photos turned 90° and the model gets lost.
 */
internal fun phoneRotationListener(context: Context, onChange: (Int) -> Unit) =
    object : OrientationEventListener(context) {
        private var last = -1
        override fun onOrientationChanged(degrees: Int) {
            if (degrees == ORIENTATION_UNKNOWN) return // flat on a table
            val rotation = surfaceRotation(degrees)
            if (rotation != last) {
                last = rotation
                onChange(rotation)
            }
        }
    }

internal fun surfaceRotation(degrees: Int): Int = when (degrees) {
    in 45..134 -> Surface.ROTATION_270
    in 135..224 -> Surface.ROTATION_180
    in 225..314 -> Surface.ROTATION_90
    else -> Surface.ROTATION_0
}

/** How far to turn text on a portrait screen so it reads straight with the phone held like that. */
internal fun textDegrees(rotation: Int): Float = when (rotation) {
    Surface.ROTATION_90 -> 90f
    Surface.ROTATION_180 -> 180f
    Surface.ROTATION_270 -> -90f
    else -> 0f
}
