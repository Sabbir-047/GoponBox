package com.cactus.goponbox.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.cactus.goponbox.data.repository.VaultRepository
import java.io.File

/**
 * Pure image downsampling and ephemeral PDF page-0 thumbnail helper preventing full-sensor
 * memory spikes and disk leaks inside [InAppDocumentViewer] and the Home Grid view.
 */
object MediaDecodeOptimizer {

    const val DEFAULT_MAX_DIMENSION_PX = 2048
    const val DEFAULT_GRID_THUMBNAIL_PX = 360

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

    /**
     * Decodes a compact in-memory thumbnail [Bitmap] bounded to [maxDimensionPx] for the Home
     * 2-column grid cards.
     */
    fun decodeGridThumbnail(
        bytes: ByteArray,
        maxDimensionPx: Int = DEFAULT_GRID_THUMBNAIL_PX
    ): Bitmap? = decodeSampledBitmap(bytes, maxDimensionPx)

    /**
     * Renders page `0` of [pdfBytes] into a compact [Bitmap] bounded to [maxDimensionPx] via an
     * ephemeral file strictly inside private `cacheDir/viewer_ephemeral`, deleting the file and
     * closing all descriptors unconditionally in `finally`. Returns `null` safely if rendering is
     * unsupported or fails.
     */
    fun renderPdfFirstPageThumbnail(
        context: Context,
        pdfBytes: ByteArray,
        maxDimensionPx: Int = DEFAULT_GRID_THUMBNAIL_PX
    ): Bitmap? {
        if (pdfBytes.isEmpty() || maxDimensionPx <= 0) return null
        val ephemeralDir = File(context.cacheDir, VaultRepository.VIEWER_EPHEMERAL_DIR)
        if (!ephemeralDir.exists() && !ephemeralDir.mkdirs()) return null

        var tempFile: File? = null
        var descriptor: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        return try {
            val file = File.createTempFile("pdf_thumb_", ".pdf", ephemeralDir)
            tempFile = file
            file.writeBytes(pdfBytes)

            descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(descriptor)
            if (renderer.pageCount <= 0) return null

            page = renderer.openPage(0)
            val pageW = page.width.coerceAtLeast(1)
            val pageH = page.height.coerceAtLeast(1)
            val scale = minOf(
                maxDimensionPx.toFloat() / pageW.toFloat(),
                maxDimensionPx.toFloat() / pageH.toFloat()
            ).coerceAtMost(1f)
            val targetW = (pageW * scale).toInt().coerceAtLeast(1)
            val targetH = (pageH * scale).toInt().coerceAtLeast(1)

            Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { bmp ->
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { page?.close() }
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            tempFile?.let { file ->
                runCatching { if (file.exists()) file.delete() }
            }
            runCatching {
                if (ephemeralDir.exists() && ephemeralDir.listFiles()?.isEmpty() == true) {
                    ephemeralDir.delete()
                }
            }
        }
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
