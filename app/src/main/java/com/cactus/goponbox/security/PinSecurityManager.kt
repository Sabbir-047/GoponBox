package com.cactus.goponbox.security

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Outcome of verifying a custom vault PIN via [PinSecurityManager.verifyPin].
 */
sealed class PinVerificationResult {
    data object Success : PinVerificationResult()
    data object NotConfigured : PinVerificationResult()
    data class InvalidFormat(val reason: String) : PinVerificationResult()
    data class Incorrect(val failedAttempts: Int, val remainingAttempts: Int) : PinVerificationResult()
    data class CooldownActive(val remainingMillis: Long, val failedAttempts: Int) : PinVerificationResult()
}

/**
 * Manages the optional 4–6 digit custom vault PIN without storing plaintext credentials or using
 * deprecated `EncryptedSharedPreferences`.
 *
 * PIN digests are derived with `PBKDF2WithHmacSHA256` using a unique 16-byte random salt and at
 * least 100,000 iterations, and the serialized record (salt, digest, failed-attempt count, and
 * cooldown deadline) is authenticated & encrypted inside `filesDir/vault_pin.dat` via [KeystoreManager]
 * AES-256-GCM.
 */
class PinSecurityManager(
    context: Context,
    private val keystoreManager: KeystoreManager = KeystoreManager(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val pbkdf2Iterations: Int = DEFAULT_PBKDF2_ITERATIONS
) {

    init {
        require(pbkdf2Iterations >= MIN_PBKDF2_ITERATIONS) {
            "PBKDF2 iterations must be at least $MIN_PBKDF2_ITERATIONS."
        }
    }

    private val appContext: Context = context.applicationContext
    private val pinStateFile: File = File(appContext.filesDir, PIN_STATE_FILE_NAME)
    private val pinStateTempFile: File = File(appContext.filesDir, "$PIN_STATE_FILE_NAME.tmp")
    private val stateLock = Any()

    private data class StoredPinRecord(
        val iterations: Int,
        val salt: ByteArray,
        val hash: ByteArray,
        val failedAttempts: Int,
        val cooldownUntilMs: Long
    ) {
        fun wipeSensitive() {
            hash.fill(0)
        }
    }

    /**
     * Validates that [pin] contains 4 to 6 ASCII digits (`0`–`9`).
     */
    fun validatePinFormat(pin: String): String? {
        if (pin.length !in MIN_PIN_LENGTH..MAX_PIN_LENGTH) {
            return "Vault PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits."
        }
        if (!pin.all { it in '0'..'9' }) {
            return "Vault PIN must contain digits 0–9 only."
        }
        return null
    }

    /**
     * Returns `true` when an encrypted vault PIN record exists and decrypts cleanly.
     */
    fun isPinConfigured(): Boolean = synchronized(stateLock) {
        val record = readRecordOrNull() ?: return@synchronized false
        val configured = record.salt.size == SALT_LENGTH_BYTES && record.hash.size == HASH_LENGTH_BYTES
        record.wipeSensitive()
        configured
    }

    /**
     * Returns the current consecutive failed PIN attempt count (`0` when unconfigured).
     */
    fun getFailedAttempts(): Int = synchronized(stateLock) {
        val record = readRecordOrNull() ?: return@synchronized 0
        val count = record.failedAttempts
        record.wipeSensitive()
        count
    }

    /**
     * Returns remaining cooldown time in milliseconds (`0` when no cooldown is active).
     */
    fun getCooldownRemainingMillis(): Long = synchronized(stateLock) {
        val record = readRecordOrNull() ?: return@synchronized 0L
        val remaining = (record.cooldownUntilMs - clockMs()).coerceAtLeast(0L)
        record.wipeSensitive()
        remaining
    }

    /**
     * Generates a fresh 16-byte random salt, derives a 256-bit `PBKDF2WithHmacSHA256` digest,
     * and persists the Keystore AES-256-GCM encrypted record without touching plaintext storage.
     */
    fun setPin(pin: String) {
        val formatError = validatePinFormat(pin)
        require(formatError == null) { formatError ?: "Invalid vault PIN format." }

        val salt = ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val hash = derivePinHash(pin, salt, pbkdf2Iterations)
        val record = StoredPinRecord(
            iterations = pbkdf2Iterations,
            salt = salt,
            hash = hash,
            failedAttempts = 0,
            cooldownUntilMs = 0L
        )
        try {
            synchronized(stateLock) {
                writeRecord(record)
            }
        } finally {
            record.wipeSensitive()
        }
    }

    /**
     * Verifies [candidatePin] in constant time and enforces a short cooldown after
     * [MAX_FAILED_ATTEMPTS] consecutive failed attempts.
     */
    fun verifyPin(candidatePin: String): PinVerificationResult {
        val formatError = validatePinFormat(candidatePin)
        if (formatError != null) {
            return PinVerificationResult.InvalidFormat(formatError)
        }

        return synchronized(stateLock) {
            val record = readRecordOrNull() ?: return@synchronized PinVerificationResult.NotConfigured
            try {
                val now = clockMs()
                if (record.cooldownUntilMs > now) {
                    return@synchronized PinVerificationResult.CooldownActive(
                        remainingMillis = record.cooldownUntilMs - now,
                        failedAttempts = record.failedAttempts
                    )
                }

                val candidateHash = derivePinHash(candidatePin, record.salt, record.iterations)
                val matches = try {
                    MessageDigest.isEqual(candidateHash, record.hash)
                } finally {
                    candidateHash.fill(0)
                }

                if (matches) {
                    if (record.failedAttempts != 0 || record.cooldownUntilMs != 0L) {
                        writeRecord(
                            record.copy(
                                failedAttempts = 0,
                                cooldownUntilMs = 0L
                            )
                        )
                    }
                    PinVerificationResult.Success
                } else {
                    val updatedFailures = record.failedAttempts + 1
                    val cooldownUntil = if (updatedFailures >= MAX_FAILED_ATTEMPTS) {
                        now + COOLDOWN_DURATION_MS
                    } else {
                        0L
                    }
                    writeRecord(
                        record.copy(
                            failedAttempts = updatedFailures,
                            cooldownUntilMs = cooldownUntil
                        )
                    )
                    if (cooldownUntil > now) {
                        PinVerificationResult.CooldownActive(
                            remainingMillis = COOLDOWN_DURATION_MS,
                            failedAttempts = updatedFailures
                        )
                    } else {
                        PinVerificationResult.Incorrect(
                            failedAttempts = updatedFailures,
                            remainingAttempts = (MAX_FAILED_ATTEMPTS - updatedFailures).coerceAtLeast(0)
                        )
                    }
                }
            } finally {
                record.wipeSensitive()
            }
        }
    }

    /**
     * Resets failed PIN attempts and active cooldown (e.g. after successful biometric unlock).
     */
    fun resetFailedAttempts() {
        synchronized(stateLock) {
            val record = readRecordOrNull() ?: return@synchronized
            try {
                if (record.failedAttempts != 0 || record.cooldownUntilMs != 0L) {
                    writeRecord(
                        record.copy(
                            failedAttempts = 0,
                            cooldownUntilMs = 0L
                        )
                    )
                }
            } finally {
                record.wipeSensitive()
            }
        }
    }

    /**
     * Deletes the persisted vault PIN configuration completely.
     */
    fun clearPin() {
        synchronized(stateLock) {
            pinStateTempFile.delete()
            pinStateFile.delete()
        }
    }

    private fun derivePinHash(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = pin.toCharArray()
        val keySpec = PBEKeySpec(chars, salt, iterations, HASH_LENGTH_BITS)
        try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            return factory.generateSecret(keySpec).encoded
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Failed to derive vault PIN digest: ${e.message}", e)
        } finally {
            chars.fill('\u0000')
            keySpec.clearPassword()
        }
    }

    private fun writeRecord(record: StoredPinRecord) {
        val parent = pinStateFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }

        val plaintextBuffer = ByteArrayOutputStream()
        DataOutputStream(plaintextBuffer).use { out ->
            out.writeByte(RECORD_VERSION)
            out.writeInt(record.iterations)
            out.writeInt(record.salt.size)
            out.write(record.salt)
            out.writeInt(record.hash.size)
            out.write(record.hash)
            out.writeInt(record.failedAttempts)
            out.writeLong(record.cooldownUntilMs)
            out.flush()
        }
        val plaintext = plaintextBuffer.toByteArray()
        try {
            val cipher = keystoreManager.createEncryptCipher()
            val iv = cipher.iv
            require(iv.size == KeystoreManager.GCM_IV_LENGTH_BYTES) {
                "Expected ${KeystoreManager.GCM_IV_LENGTH_BYTES}-byte GCM IV."
            }
            val ciphertext = cipher.doFinal(plaintext)

            DataOutputStream(pinStateTempFile.outputStream().buffered()).use { out ->
                out.writeInt(ENVELOPE_MAGIC)
                out.writeByte(ENVELOPE_VERSION)
                out.writeByte(iv.size)
                out.write(iv)
                out.write(ciphertext)
                out.flush()
            }

            if (!pinStateTempFile.renameTo(pinStateFile)) {
                pinStateTempFile.copyTo(pinStateFile, overwrite = true)
                pinStateTempFile.delete()
            }
        } catch (e: GeneralSecurityException) {
            pinStateTempFile.delete()
            throw SecurityException("Failed to encrypt vault PIN state: ${e.message}", e)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun readRecordOrNull(): StoredPinRecord? {
        if (!pinStateFile.exists() || pinStateFile.length() <= MIN_ENVELOPE_BYTES) {
            return null
        }

        return try {
            val bytes = pinStateFile.readBytes()
            val input = DataInputStream(ByteArrayInputStream(bytes))
            val magic = input.readInt()
            val envelopeVersion = input.readUnsignedByte()
            val ivLength = input.readUnsignedByte()
            if (magic != ENVELOPE_MAGIC ||
                envelopeVersion != ENVELOPE_VERSION ||
                ivLength != KeystoreManager.GCM_IV_LENGTH_BYTES
            ) {
                return null
            }

            val iv = ByteArray(ivLength)
            input.readFully(iv)
            val ciphertext = input.readBytes()
            if (ciphertext.isEmpty()) return null

            val cipher = keystoreManager.createDecryptCipher(iv)
            val plaintext = cipher.doFinal(ciphertext)
            try {
                val payloadIn = DataInputStream(ByteArrayInputStream(plaintext))
                val recordVersion = payloadIn.readUnsignedByte()
                if (recordVersion != RECORD_VERSION) return null

                val iterations = payloadIn.readInt()
                val saltLen = payloadIn.readInt()
                if (iterations < MIN_PBKDF2_ITERATIONS || saltLen != SALT_LENGTH_BYTES) {
                    return null
                }
                val salt = ByteArray(saltLen).also { payloadIn.readFully(it) }

                val hashLen = payloadIn.readInt()
                if (hashLen != HASH_LENGTH_BYTES) return null
                val hash = ByteArray(hashLen).also { payloadIn.readFully(it) }

                val failedAttempts = payloadIn.readInt().coerceAtLeast(0)
                val cooldownUntilMs = payloadIn.readLong().coerceAtLeast(0L)

                StoredPinRecord(
                    iterations = iterations,
                    salt = salt,
                    hash = hash,
                    failedAttempts = failedAttempts,
                    cooldownUntilMs = cooldownUntilMs
                )
            } finally {
                plaintext.fill(0)
            }
        } catch (_: Throwable) {
            // Fail closed on corrupted or tampered PIN container so hardware biometric gate applies.
            null
        }
    }

    companion object {
        const val PIN_STATE_FILE_NAME = "vault_pin.dat"
        const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val MIN_PBKDF2_ITERATIONS = 100_000
        const val DEFAULT_PBKDF2_ITERATIONS = 120_000
        const val SALT_LENGTH_BYTES = 16
        const val HASH_LENGTH_BITS = 256
        const val HASH_LENGTH_BYTES = HASH_LENGTH_BITS / 8
        const val MIN_PIN_LENGTH = 4
        const val MAX_PIN_LENGTH = 6
        const val MAX_FAILED_ATTEMPTS = 5
        const val COOLDOWN_DURATION_MS = 30_000L

        private const val ENVELOPE_MAGIC = 0x4750494E // "GPIN"
        private const val ENVELOPE_VERSION = 1
        private const val RECORD_VERSION = 1
        private const val MIN_ENVELOPE_BYTES = 4 + 1 + 1 + 12 + 16

        private val secureRandom = SecureRandom()
    }
}
