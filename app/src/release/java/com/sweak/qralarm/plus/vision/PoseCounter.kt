package com.sweak.qralarm.plus.vision

/**
 * A rep is down → up; a fold starts upright. Repeated observations of either endpoint never count
 * extra reps. Halfway between both the photo is often unclear: a short blur keeps the rep, a
 * longer one ([MAX_BLUR_MS]) drops it.
 */
internal class PoseCounter(private val requireUpright: Boolean = false) {
    private var downAt: Long? = null
    private var clearAt: Long? = null
    private var countedAt: Long? = null
    private var blurred = false
    var needsUpright = requireUpright
        private set

    fun sample(pose: String, confidence: Double, ms: Long): Boolean {
        val clear = confidence in 0.5..1.0 && (pose == "up" || pose == "down")
        if ((blurred || !clear) && clearAt.let { it == null || ms - it > MAX_BLUR_MS }) {
            downAt = null
            needsUpright = requireUpright
        }
        blurred = !clear
        if (!clear) return false
        clearAt = ms
        if (pose == "down") {
            if (!needsUpright) downAt = ms
            return false
        }
        needsUpright = false
        val down = downAt ?: return false
        downAt = null
        if (ms - down !in 250L..6500L || countedAt.let { it != null && ms - it < MIN_REP_MS }) return false
        countedAt = ms
        return true
    }

    private companion object {
        const val MAX_BLUR_MS = 1_500L
        /** Nobody does two in less: it is the model hesitating halfway. */
        const val MIN_REP_MS = 700L
    }
}
