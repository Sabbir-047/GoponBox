package com.cactus.goponbox.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CryptoEngineTest {

    private fun generateAes256Key(): SecretKey {
        val generator = KeyGenerator.getInstance("AES")
        generator.init(256)
        return generator.generateKey()
    }

    private fun engineWithKey(key: SecretKey): CryptoEngine {
        return CryptoEngine(KeystoreManager(testKeyProvider = { key }))
    }

    private fun assertDecryptFails(engine: CryptoEngine, encryptedBytes: ByteArray, label: String) {
        try {
            val out = ByteArrayOutputStream()
            engine.decryptStream(ByteArrayInputStream(encryptedBytes), out)
            fail("Expected SecurityException for $label, but decryption succeeded.")
        } catch (expected: SecurityException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }

    @Test
    fun encryptAndDecryptSmallTextRoundTrip() {
        val engine = engineWithKey(generateAes256Key())
        val originalText = "গোপনবক্স: Confidential AES-256-GCM payload — 1234567890!"
        val plaintextBytes = originalText.toByteArray(Charsets.UTF_8)

        val encryptedStream = ByteArrayOutputStream()
        engine.encryptStream(ByteArrayInputStream(plaintextBytes), encryptedStream)
        val encryptedBytes = encryptedStream.toByteArray()

        assertEquals(CryptoEngine.FORMAT_VERSION, encryptedBytes[0])
        assertEquals(KeystoreManager.GCM_IV_LENGTH_BYTES.toByte(), encryptedBytes[1])
        assertTrue(encryptedBytes.size >= CryptoEngine.HEADER_SIZE_BYTES + plaintextBytes.size + 16)

        val decryptedStream = ByteArrayOutputStream()
        engine.decryptStream(ByteArrayInputStream(encryptedBytes), decryptedStream)

        assertEquals(originalText, decryptedStream.toByteArray().toString(Charsets.UTF_8))
        assertArrayEquals(plaintextBytes, decryptedStream.toByteArray())
    }

    @Test
    fun encryptAndDecryptMultiChunkStream() {
        val engine = engineWithKey(generateAes256Key())
        val payloadSize = (2.5 * 1024 * 1024).toInt() // 2.5 MB across >300 chunks of 8192 bytes
        val originalBytes = ByteArray(payloadSize) { index -> ((index * 31 + 7) and 0xFF).toByte() }

        val encryptedStream = ByteArrayOutputStream(payloadSize + 64)
        engine.encryptStream(ByteArrayInputStream(originalBytes), encryptedStream)
        val encryptedBytes = encryptedStream.toByteArray()

        val decryptedStream = ByteArrayOutputStream(payloadSize)
        engine.decryptStream(ByteArrayInputStream(encryptedBytes), decryptedStream)

        assertArrayEquals(originalBytes, decryptedStream.toByteArray())
    }

    @Test
    fun repeatedEncryptionGeneratesUniqueIvAndCiphertext() {
        val engine = engineWithKey(generateAes256Key())
        val plaintext = "Identical secret document content".toByteArray(Charsets.UTF_8)

        val out1 = ByteArrayOutputStream()
        val out2 = ByteArrayOutputStream()
        engine.encryptStream(ByteArrayInputStream(plaintext), out1)
        engine.encryptStream(ByteArrayInputStream(plaintext), out2)

        val cipher1 = out1.toByteArray()
        val cipher2 = out2.toByteArray()

        val iv1 = cipher1.copyOfRange(2, CryptoEngine.HEADER_SIZE_BYTES)
        val iv2 = cipher2.copyOfRange(2, CryptoEngine.HEADER_SIZE_BYTES)

        assertFalse("Each encryption must produce a unique 12-byte IV.", iv1.contentEquals(iv2))
        assertFalse("Identical plaintexts must not yield identical ciphertexts.", cipher1.contentEquals(cipher2))
    }

    @Test
    fun tamperedCiphertextFailsAuthentication() {
        val engine = engineWithKey(generateAes256Key())
        val plaintext = "Integrity-protected financial ledger data".toByteArray(Charsets.UTF_8)

        val encryptedOut = ByteArrayOutputStream()
        engine.encryptStream(ByteArrayInputStream(plaintext), encryptedOut)
        val encrypted = encryptedOut.toByteArray()

        // Flip a bit inside the ciphertext payload (after the 14-byte header)
        val tamperedPayload = encrypted.copyOf()
        val targetIndex = CryptoEngine.HEADER_SIZE_BYTES + 4
        tamperedPayload[targetIndex] = (tamperedPayload[targetIndex].toInt() xor 0x55).toByte()
        assertDecryptFails(engine, tamperedPayload, "tampered ciphertext byte")

        // Flip a bit inside the 12-byte IV header
        val tamperedIv = encrypted.copyOf()
        tamperedIv[3] = (tamperedIv[3].toInt() xor 0xFF).toByte()
        assertDecryptFails(engine, tamperedIv, "tampered IV header byte")
    }

    @Test
    fun truncatedOrInvalidHeaderFailsSafely() {
        val engine = engineWithKey(generateAes256Key())
        val validOut = ByteArrayOutputStream()
        engine.encryptStream(ByteArrayInputStream("header-check".toByteArray()), validOut)
        val validEncrypted = validOut.toByteArray()

        // 1. Empty input
        assertDecryptFails(engine, ByteArray(0), "empty stream")

        // 2. Short header (fewer than 14 bytes)
        assertDecryptFails(engine, validEncrypted.copyOfRange(0, 6), "short header")

        // 3. Wrong format version byte
        val badVersion = validEncrypted.copyOf().apply { this[0] = 0x02 }
        assertDecryptFails(engine, badVersion, "unsupported format version")

        // 4. Invalid IV length byte
        val badIvLen = validEncrypted.copyOf().apply { this[1] = 16 }
        assertDecryptFails(engine, badIvLen, "invalid IV length")

        // 5. Valid 14-byte header with truncated ciphertext/tag
        val truncatedBody = validEncrypted.copyOfRange(0, CryptoEngine.HEADER_SIZE_BYTES + 4)
        assertDecryptFails(engine, truncatedBody, "truncated ciphertext/tag")
    }

    @Test
    fun wrongKeyFailsDecryption() {
        val encryptingEngine = engineWithKey(generateAes256Key())
        val wrongKeyEngine = engineWithKey(generateAes256Key())
        val plaintext = "Master-key bound secret".toByteArray(Charsets.UTF_8)

        val encryptedOut = ByteArrayOutputStream()
        encryptingEngine.encryptStream(ByteArrayInputStream(plaintext), encryptedOut)

        assertDecryptFails(wrongKeyEngine, encryptedOut.toByteArray(), "wrong AES-256 key")
    }
}

