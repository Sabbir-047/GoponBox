package com.cactus.goponbox.security

import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor

/**
 * Extracts raw encoded image bytes directly from a CameraX [ImageProxy] in memory without
 * touching MediaStore, DCIM, Pictures, or any filesystem temp/cache path.
 */
object ImageProxyByteExtractor {

    /**
     * Reads plane 0 from [imageProxy] into a fresh [ByteArray] and closes [imageProxy]
     * unconditionally in a `finally` block.
     */
    fun extractJpegBytes(imageProxy: ImageProxy): ByteArray {
        try {
            val planes = imageProxy.planes
            require(planes.isNotEmpty()) { "Captured frame contains no image planes." }
            val buffer: ByteBuffer = planes[0].buffer.duplicate()
            buffer.rewind()
            val byteCount = buffer.remaining()
            require(byteCount > 0) { "Captured image buffer is empty." }
            val bytes = ByteArray(byteCount)
            buffer.get(bytes)
            return bytes
        } finally {
            imageProxy.close()
        }
    }
}

/**
 * Zero-gallery in-memory capture coordinator using CameraX [ImageCapture.OnImageCapturedCallback].
 *
 * Avoids `ImageCapture.OutputFileOptions`, ensuring captured frames exist only as transient
 * RAM buffers before AES-256-GCM encryption into `filesDir/vault_blobs`.
 */
object PrivateCameraCapture {

    const val JPEG_MIME_TYPE = "image/jpeg"

    /**
     * Generates a filesystem-safe timestamped filename (`Private_Photo_YYYYMMDD_HHmmss.jpg`).
     */
    fun createTimestampedFileName(timestampMs: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "Private_Photo_${formatter.format(Date(timestampMs))}.jpg"
    }

    /**
     * Triggers an in-memory JPEG capture via [imageCapture] and passes extracted bytes cleanly to
     * [onImageCaptured], always closing the underlying [ImageProxy].
     */
    fun captureInMemory(
        imageCapture: ImageCapture,
        executor: Executor,
        onImageCaptured: (ByteArray) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        imageCapture.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bytes = ImageProxyByteExtractor.extractJpegBytes(image)
                        onImageCaptured(bytes)
                    } catch (t: Throwable) {
                        onError(t)
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }
}
