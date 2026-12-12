package com.cactus.goponbox.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * Pure image downsampling helper preventing full-sensor memory spikes when decoding encrypted
 * photos inside [InAppDocumentViewer].
 */
object MediaDecodeOptimizer {

    const val DEFAULT_MAX_DIMENSION_PX = 2048

    /**
     * Computes a power-of-two `inSampleSize` so decoded dimensions do not exceed
     * [maxDimensionPx]. Returns `1` for invalid/non-positive dimensions or bounds.
     */
    fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxDimensionPx <= 0) return 1
        var sampleSize = 1
        while ((rawWidth / sampleSize) > maxDimensionPx || (rawHeight / sampleSize) > maxDimensionPx) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /**
     * Inspects image bounds without allocating pixel memory, then decodes a downsampled [Bitmap]
     * bounded to [maxDimensionPx], or `null` when [bytes] are empty or undecodable.
     */
    fun decodeSampledBitmap(
        bytes: ByteArray,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): Bitmap? {
        if (bytes.isEmpty()) return null
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
        val decodeOptions = createSampledDecodeOptions(boundsOptions, maxDimensionPx) ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
    }

    internal fun createSampledDecodeOptions(
        boundsOptions: BitmapFactory.Options,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX
    ): BitmapFactory.Options? {
        val rawWidth = boundsOptions.outWidth
        val rawHeight = boundsOptions.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) return null
        return BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(rawWidth, rawHeight, maxDimensionPx)
        }
    }
}
