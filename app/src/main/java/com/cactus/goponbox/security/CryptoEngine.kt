package com.cactus.goponbox.security

import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream

/**
 * Chunked AES-256-GCM stream encryption and decryption engine.
 *
 * Streams payloads in fixed [BUFFER_SIZE_BYTES] (8 KB) chunks so large files maintain
 * constant heap memory usage. Output payloads follow the `.dat` binary wire format:
 *
 * - Byte `0`: Format version (`0x01`)
 * - Byte `1`: IV length (`12`)
 * - Bytes `2..13`: 12-byte random IV from `cipher.iv`
 * - Bytes `14..EOF`: AES-256-GCM ciphertext + 16-byte authentication tag
 */
class CryptoEngine(
    private val keystoreManager: KeystoreManager = KeystoreManager()
) {

    /**
     * Encrypts [input] into [output] using a fresh random IV and AES-256-GCM framing.
     *
     * Caller retains ownership of [input] and [output] streams.
     */
    fun encryptStream(input: InputStream, output: OutputStream) {
        val cipher = keystoreManager.createEncryptCipher()
        val iv = cipher.iv
        if (iv == null || iv.size != KeystoreManager.GCM_IV_LENGTH_BYTES) {
            throw SecurityException(
                "Invalid cipher IV length: expected ${KeystoreManager.GCM_IV_LENGTH_BYTES}, got ${iv?.size}."
            )
        }

        output.write(FORMAT_VERSION.toInt())
        output.write(iv.size)
        output.write(iv)

        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        val cipherOut = CipherOutputStream(NonClosingOutputStream(output), cipher)
        try {
            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                cipherOut.write(buffer, 0, bytesRead)
            }
        } finally {
            cipherOut.close()
        }
        output.flush()
    }

    /**
     * Validates the `.dat` binary header and decrypts [input] into [output].
     *
     * Throws [SecurityException] if the header is invalid/truncated or if GCM authentication fails.
     * Caller retains ownership of [input] and [output] streams.
     */
    fun decryptStream(input: InputStream, output: OutputStream) {
        val versionByte = input.read()
        if (versionByte == -1) {
            throw SecurityException("Encrypted stream is empty: missing format version header.")
        }
        if (versionByte.toByte() != FORMAT_VERSION) {
            throw SecurityException("Unsupported encrypted format version: $versionByte.")
        }

        val ivLength = input.read()
        if (ivLength == -1) {
            throw SecurityException("Encrypted stream is truncated: missing IV length.")
        }
        if (ivLength != KeystoreManager.GCM_IV_LENGTH_BYTES) {
            throw SecurityException("Invalid IV length in header: $ivLength.")
        }

        val iv = readExactBytes(input, ivLength)
        val cipher = keystoreManager.createDecryptCipher(iv)

        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        val cipherIn = CipherInputStream(NonClosingInputStream(input), cipher)
        try {
            while (true) {
                val bytesRead = cipherIn.read(buffer)
                if (bytesRead == -1) break
                output.write(buffer, 0, bytesRead)
            }
            output.flush()
        } catch (e: IOException) {
            val cause = e.cause
            if (cause is AEADBadTagException || cause is GeneralSecurityException) {
                throw SecurityException("GCM authentication failed: ciphertext tampered or wrong key.", e)
            }
            throw SecurityException("Stream decryption failed due to I/O or cipher error.", e)
        } catch (e: GeneralSecurityException) {
            throw SecurityException("GCM authentication failed: ciphertext tampered or wrong key.", e)
        } finally {
            runCatching { cipherIn.close() }
        }
    }

    private fun readExactBytes(input: InputStream, expectedLength: Int): ByteArray {
        val result = ByteArray(expectedLength)
        var totalRead = 0
        while (totalRead < expectedLength) {
            val read = input.read(result, totalRead, expectedLength - totalRead)
            if (read == -1) {
                throw SecurityException(
                    "Encrypted stream is truncated: expected $expectedLength IV bytes, got $totalRead."
                )
            }
            totalRead += read
        }
        return result
    }

    private class NonClosingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun close() {
            out.flush()
        }
    }

    private class NonClosingInputStream(input: InputStream) : FilterInputStream(input) {
        override fun close() {
            // Caller retains ownership of underlying input stream.
        }
    }

    companion object {
        const val FORMAT_VERSION: Byte = 0x01
        const val BUFFER_SIZE_BYTES: Int = 8192
        const val HEADER_SIZE_BYTES: Int = 2 + KeystoreManager.GCM_IV_LENGTH_BYTES
    }
}
