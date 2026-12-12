package com.cactus.goponbox.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaDecodeOptimizerTest {

    @Test
    fun calculateInSampleSizeComputesPowerOfTwoAndHandlesInvalidBounds() {
        assertEquals(1, MediaDecodeOptimizer.calculateInSampleSize(1024, 768, 2048))
        assertEquals(1, MediaDecodeOptimizer.calculateInSampleSize(2048, 2048, 2048))
        assertEquals(2, MediaDecodeOptimizer.calculateInSampleSize(4000, 3000, 2048))
        assertEquals(4, MediaDecodeOptimizer.calculateInSampleSize(6000, 4000, 2048))

        // Invalid dimensions fall back safely to 1.
        assertEquals(1, MediaDecodeOptimizer.calculateInSampleSize(0, 1000, 2048))
        assertEquals(1, MediaDecodeOptimizer.calculateInSampleSize(1000, -5, 2048))
        assertEquals(1, MediaDecodeOptimizer.calculateInSampleSize(1000, 1000, 0))
    }

    @Test
    fun createSampledDecodeOptionsRejectsUndecodableBoundsAndSetsSampleSize() {
        val corruptBounds = BitmapFactory.Options().apply {
            outWidth = -1
            outHeight = -1
        }
        assertNull(MediaDecodeOptimizer.createSampledDecodeOptions(corruptBounds, 2048))

        val highResBounds = BitmapFactory.Options().apply {
            outWidth = 4032
            outHeight = 3024
        }
        val sampledOptions = MediaDecodeOptimizer.createSampledDecodeOptions(highResBounds, 2048)
        assertNotNull(sampledOptions)
        assertEquals(2, sampledOptions?.inSampleSize)
    }

    @Test
    fun decodeSampledBitmapDownsamplesLargePngAndRejectsEmptyInput() {
        assertNull(MediaDecodeOptimizer.decodeSampledBitmap(ByteArray(0)))

        val sourceBitmap = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888)
        val encoded = ByteArrayOutputStream().use { out ->
            sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        sourceBitmap.recycle()

        val sampled = MediaDecodeOptimizer.decodeSampledBitmap(encoded, maxDimensionPx = 400)
        assertNotNull(sampled)
        assertTrue("Sampled width must not exceed maxDimensionPx", (sampled?.width ?: Int.MAX_VALUE) <= 400)
        assertTrue("Sampled height must not exceed maxDimensionPx", (sampled?.height ?: Int.MAX_VALUE) <= 400)
        sampled?.recycle()
    }
}
