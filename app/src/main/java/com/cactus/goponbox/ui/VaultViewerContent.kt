package com.cactus.goponbox.ui

import android.media.MediaDataSource
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.EphemeralPdfSession
import java.util.Locale

/**
 * Viewer rendering categories supported by [InAppDocumentViewer].
 */
enum class VaultViewerFormat {
    IMAGE,
    PDF,
    TEXT,
    AUDIO,
    VIDEO,
    UNSUPPORTED
}

/**
 * Decrypted in-app viewer payload held in UI state solely while [InAppDocumentViewer] is open.
 */
sealed class VaultViewerContent {
    abstract val document: VaultFileEntity

    class ImageContent(
        override val document: VaultFileEntity,
        val bytes: ByteArray
    ) : VaultViewerContent()

    class PdfContent(
        override val document: VaultFileEntity,
        val ephemeralSession: EphemeralPdfSession
    ) : VaultViewerContent()

    data class TextContent(
        override val document: VaultFileEntity,
        val text: String,
        val lineCount: Int,
        val isTruncated: Boolean
    ) : VaultViewerContent()

    class MediaContent(
        override val document: VaultFileEntity,
        val bytes: ByteArray,
        val isVideo: Boolean
    ) : VaultViewerContent()

    data class UnsupportedContent(
        override val document: VaultFileEntity
    ) : VaultViewerContent()

    /**
     * Releases any backing descriptor/ephemeral file and zeroes decrypted byte arrays in RAM.
     */
    fun dispose() {
        when (this) {
            is ImageContent -> bytes.fill(0)
            is MediaContent -> bytes.fill(0)
            is PdfContent -> ephemeralSession.close()
            is TextContent, is UnsupportedContent -> Unit
        }
    }
}

/**
 * In-memory seekable [MediaDataSource] streaming decrypted media bytes to `MediaPlayer`
 * without persisting plaintext audio or video files to storage.
 */
class ByteArrayMediaDataSource(
    private val data: ByteArray
) : MediaDataSource() {

    private val lock = Any()
    @Volatile
    private var isClosed = false

    override fun getSize(): Long = synchronized(lock) {
        if (isClosed) -1L else data.size.toLong()
    }

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        synchronized(lock) {
            if (isClosed) return -1
            if (position < 0L || position >= data.size.toLong()) return -1
            if (size <= 0) return 0

            val start = position.toInt()
            val available = data.size - start
            val count = minOf(size, available, buffer.size - offset)
            if (count <= 0) return 0
            System.arraycopy(data, start, buffer, offset, count)
            return count
        }
    }

    override fun close() {
        synchronized(lock) {
            if (!isClosed) {
                isClosed = true
                data.fill(0)
            }
        }
    }
}

data class DecodedTextPreview(
    val text: String,
    val lineCount: Int,
    val isTruncated: Boolean
)

/**
 * Maps a vault item's MIME type and original filename into an in-app viewer format.
 */
fun classifyViewerFormat(mimeType: String, originalName: String): VaultViewerFormat {
    val mime = mimeType.trim().lowercase(Locale.US).substringBefore(';').trim()
    val ext = originalName.substringAfterLast('.', "").trim().lowercase(Locale.US)

    return when {
        mime == PDF_MIME || ext == "pdf" -> VaultViewerFormat.PDF
        mime.startsWith("image/") || ext in IMAGE_EXTENSIONS -> VaultViewerFormat.IMAGE
        mime.startsWith("audio/") || ext in AUDIO_EXTENSIONS -> VaultViewerFormat.AUDIO
        mime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> VaultViewerFormat.VIDEO
        mime.startsWith("text/") || mime in TEXT_MIMES || ext in TEXT_EXTENSIONS -> VaultViewerFormat.TEXT
        else -> VaultViewerFormat.UNSUPPORTED
    }
}

/**
 * Decodes UTF-8 text safely for display, capping overly large payloads to avoid UI freezes.
 */
fun decodeTextPreview(rawBytes: ByteArray): DecodedTextPreview {
    if (rawBytes.isEmpty()) {
        return DecodedTextPreview(text = "", lineCount = 0, isTruncated = false)
    }

    val isByteTruncated = rawBytes.size > MAX_TEXT_PREVIEW_BYTES
    val slice = if (isByteTruncated) rawBytes.copyOf(MAX_TEXT_PREVIEW_BYTES) else rawBytes
    val decoded = slice.toString(Charsets.UTF_8)
    val isCharTruncated = decoded.length > MAX_TEXT_PREVIEW_CHARS
    val finalText = if (isCharTruncated) decoded.take(MAX_TEXT_PREVIEW_CHARS) else decoded
    val lines = if (finalText.isEmpty()) 0 else finalText.count { it == '\n' } + 1

    return DecodedTextPreview(
        text = finalText,
        lineCount = lines,
        isTruncated = isByteTruncated || isCharTruncated
    )
}

private const val PDF_MIME = "application/pdf"
private const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
private const val MAX_TEXT_PREVIEW_CHARS = 200_000
private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
private val TEXT_MIMES = setOf("application/json", "application/xml", "application/xhtml+xml")
private val TEXT_EXTENSIONS = setOf("txt", "md", "markdown", "csv", "log", "json", "xml")
private val AUDIO_EXTENSIONS = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus")
private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "3gp", "m4v")
