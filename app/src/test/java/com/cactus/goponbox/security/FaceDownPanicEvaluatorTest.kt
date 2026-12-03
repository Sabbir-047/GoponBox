package com.cactus.goponbox.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceDownPanicEvaluatorTest {

    @Test
    fun ignoresInitialFaceDownSamplesUntilUprightOrTiltedSampleSeen() {
        val evaluator = FaceDownPanicEvaluator()

        // Unlocking while phone is already face-down must never trigger an instant lock loop.
        assertFalse(evaluator.onSample(0f, 0f, -9.8f))
        assertFalse(evaluator.onSample(1.2f, -0.8f, -9.5f))

        // Transitioning into upright/tilted orientation arms the panic detector.
        assertFalse(evaluator.onSample(0f, 4.5f, 8.2f))

        // Tilting downward while lateral axes stay out of face-down bounds must not fire yet.
        assertFalse(evaluator.onSample(4.6f, 0f, -9.1f))
        assertFalse(evaluator.onSample(0f, -4.6f, -9.1f))
        assertFalse(evaluator.onSample(0f, 0f, -8.4f))

        // Crossing strict face-down thresholds after an upright sample triggers once.
        assertTrue(evaluator.onSample(0.4f, -0.5f, -9.4f))

        // Further face-down events remain debounced until reset().
        assertFalse(evaluator.onSample(0f, 0f, -9.8f))
    }

    @Test
    fun resetRearmsDetectorFromScratch() {
        val evaluator = FaceDownPanicEvaluator()
        assertFalse(evaluator.onSample(0f, 0f, 9.8f))
        assertTrue(evaluator.onSample(0f, 0f, -9.2f))

        evaluator.reset()

        // After reset(), initial face-down sample again does not trigger without an upright reading.
        assertFalse(evaluator.onSample(0f, 0f, -9.6f))
        assertFalse(evaluator.onSample(0.5f, 0.2f, 9.6f))
        assertTrue(evaluator.onSample(-0.3f, 0.2f, -8.6f))
    }
}
