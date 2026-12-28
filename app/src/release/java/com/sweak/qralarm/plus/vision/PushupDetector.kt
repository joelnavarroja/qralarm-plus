package com.sweak.qralarm.plus.vision

/** A full movement needs two confident observations close together. */
internal class PushupDetector {
    private var downAt: Long? = null

    fun sample(pose: String, confidence: Double, ms: Long): Boolean {
        if (confidence !in 0.5..1.0 || pose == "none") {
            downAt = null
            return false
        }
        val down = downAt
        downAt = if (pose == "down") ms else null
        return pose == "up" && down != null && ms - down in 250L..6500L
    }
}
