package com.cactus.goponbox.security

import kotlin.math.abs

/**
 * Pure accelerometer orientation evaluator for Face-Down Panic Lock.
 *
 * Requires at least one non-face-down sample before triggering on face-down orientation
 * (`z < -8.5f && abs(x) < 4.5f && abs(y) < 4.5f`) so unlocking a phone while already face-down
 * does not trigger an instant lock loop.
 */
class FaceDownPanicEvaluator {

    private var hasSeenNonFaceDownSample: Boolean = false
    private var triggered: Boolean = false

    fun reset() {
        hasSeenNonFaceDownSample = false
        triggered = false
    }

    fun isFaceDown(x: Float, y: Float, z: Float): Boolean {
        return z < FACE_DOWN_Z_THRESHOLD &&
            abs(x) < LATERAL_AXIS_LIMIT &&
            abs(y) < LATERAL_AXIS_LIMIT
    }

    /**
     * Evaluates an accelerometer reading (`x`, `y`, `z` in m/s^2) and returns `true` on the first
     * transition from an upright/tilted orientation into face-down orientation.
     */
    fun onSample(x: Float, y: Float, z: Float): Boolean {
        if (triggered) return false

        val faceDown = isFaceDown(x, y, z)
        if (!hasSeenNonFaceDownSample) {
            if (!faceDown) {
                hasSeenNonFaceDownSample = true
            }
            return false
        }

        if (faceDown) {
            triggered = true
            return true
        }
        return false
    }

    companion object {
        const val FACE_DOWN_Z_THRESHOLD = -8.5f
        const val LATERAL_AXIS_LIMIT = 4.5f
    }
}
