package com.sweak.qralarm.plus.vision

/** A fold starts upright. Repeated observations of either endpoint never count extra reps. */
internal class PoseCounter(private val requireUpright: Boolean = false) {
    private var downAt: Long? = null
    var needsUpright = requireUpright
        private set

    fun sample(pose: String, confidence: Double, ms: Long): Boolean {
        if (confidence !in 0.5..1.0 || (pose != "up" && pose != "down")) {
            downAt = null
            needsUpright = requireUpright
            return false
        }
        if (pose == "down") {
            if (!needsUpright) downAt = ms
            return false
        }
        needsUpright = false
        val down = downAt
        downAt = null
        return down != null && ms - down in 250L..6500L
    }
}
