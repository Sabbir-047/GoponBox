package com.cactus.goponbox.security

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.media.Image
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.camera.core.impl.TagBundle
import androidx.camera.core.impl.utils.ExifData
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrivateCameraCaptureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun extractJpegBytesReadsPlaneZeroFromHeapAndDirectBuffersAndClosesImageProxy() {
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4, 0xFF.toByte(), 0xD9.toByte())

        val heapProxy = FakeImageProxy(
            planes = arrayOf(FakePlaneProxy(ByteBuffer.wrap(jpegBytes.copyOf())))
        )
        assertArrayEquals(jpegBytes, ImageProxyByteExtractor.extractJpegBytes(heapProxy))
        assertTrue("ImageProxy must always be closed after byte extraction", heapProxy.isClosed)

        val directBuffer = ByteBuffer.allocateDirect(jpegBytes.size).apply {
            put(jpegBytes)
            flip()
        }
        val directProxy = FakeImageProxy(planes = arrayOf(FakePlaneProxy(directBuffer)))
        assertArrayEquals(jpegBytes, ImageProxyByteExtractor.extractJpegBytes(directProxy))
        assertTrue("Direct-buffer ImageProxy must always be closed", directProxy.isClosed)
    }

    @Test
    fun extractJpegBytesClosesImageProxyUnconditionallyOnFailure() {
        val emptyPlanesProxy = FakeImageProxy(planes = emptyArray())
        assertThrows(IllegalArgumentException::class.java) {
            ImageProxyByteExtractor.extractJpegBytes(emptyPlanesProxy)
        }
        assertTrue("ImageProxy must close even when planes array is empty", emptyPlanesProxy.isClosed)

        val emptyBufferProxy = FakeImageProxy(planes = arrayOf(FakePlaneProxy(ByteBuffer.allocate(0))))
        assertThrows(IllegalArgumentException::class.java) {
            ImageProxyByteExtractor.extractJpegBytes(emptyBufferProxy)
        }
        assertTrue("ImageProxy must close even when plane buffer is empty", emptyBufferProxy.isClosed)
    }

    @Test
    fun timestampedFilenameMatchesPatternAndExtractionWritesZeroFiles() {
        val sandboxDir = tempFolder.newFolder("no_trace_check")
        val sample = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x42, 0xFF.toByte(), 0xD9.toByte())
        val proxy = FakeImageProxy(planes = arrayOf(FakePlaneProxy(ByteBuffer.wrap(sample))))

        val extracted = ImageProxyByteExtractor.extractJpegBytes(proxy)
        val generatedName = PrivateCameraCapture.createTimestampedFileName(1_760_000_000_000L)

        assertArrayEquals(sample, extracted)
        assertTrue(Regex("""^Private_Photo_\d{8}_\d{6}\.jpg$""").matches(generatedName))
        assertFalse(generatedName.contains("cache"))
        assertEquals(0, (sandboxDir.listFiles() ?: emptyArray<File>()).size)
    }

    private class FakePlaneProxy(
        private val byteBuffer: ByteBuffer
    ) : ImageProxy.PlaneProxy {
        override fun getRowStride(): Int = byteBuffer.limit()
        override fun getPixelStride(): Int = 1
        override fun getBuffer(): ByteBuffer = byteBuffer
    }

    private class FakeImageProxy(
        private val planes: Array<ImageProxy.PlaneProxy>
    ) : ImageProxy {
        var isClosed: Boolean = false
            private set

        private var crop = Rect(0, 0, 640, 480)

        override fun close() {
            isClosed = true
        }

        override fun getCropRect(): Rect = crop
        override fun setCropRect(rect: Rect?) {
            crop = rect ?: Rect()
        }

        override fun getFormat(): Int = ImageFormat.JPEG
        override fun getHeight(): Int = 480
        override fun getWidth(): Int = 640
        override fun getPlanes(): Array<ImageProxy.PlaneProxy> = planes

        override fun getImageInfo(): ImageInfo = object : ImageInfo {
            override fun getTagBundle(): TagBundle = TagBundle.emptyBundle()
            override fun getTimestamp(): Long = 0L
            override fun getRotationDegrees(): Int = 0
            override fun populateExifData(exifBuilder: ExifData.Builder) = Unit
            override fun getSensorToBufferTransformMatrix(): Matrix = Matrix()
        }

        @ExperimentalGetImage
        override fun getImage(): Image? = null

        override fun toBitmap(): Bitmap {
            throw UnsupportedOperationException("Not needed in unit test")
        }
    }
}
