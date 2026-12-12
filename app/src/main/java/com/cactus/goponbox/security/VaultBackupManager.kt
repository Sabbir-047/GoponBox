package com.cactus.goponbox.security

import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.VaultRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Base exception for `.gbox` encrypted backup export and import errors.
 */
sealed class VaultBackupException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/**
 * Thrown when AES-256-GCM authentication fails on `.gbox` decryption due to an incorrect
 * passphrase or tampered ciphertext/tag.
 */
class InvalidBackupPassphraseException(
    message: String = "Incorrect backup passphrase or corrupted backup payload.",
    cause: Throwable? = null
) : VaultBackupException(message, cause)

/**
 * Thrown when the `.gbox` header, version, envelope length, or inner archive is malformed.
 */
class CorruptedBackupException(
    message: String,
    cause: Throwable? = null
) : VaultBackupException(message, cause)

/**
 * Summary returned after exporting an encrypted `.gbox` backup archive.
 */
data class BackupExportResult(
    val exportedCount: Int,
    val totalEncryptedBytes: Long
)

/**
 * Summary returned after decrypting and importing a `.gbox` backup archive.
 */
data class BackupImportResult(
    val importedCount: Int,
    val skippedCount: Int,
    val totalInBackup: Int
)

/**
 * Coordinates zero-leak offline `.gbox` encrypted backup export and restore.
 *
 * Wire envelope layout:
 * - Bytes `0..3`: 4-byte ASCII magic header (`GBOX`)
 * - Byte `4`: 1-byte format version (`0x01`)
 * - Bytes `5..20`: 16-byte random salt (`PBKDF2WithHmacSHA256`, 100,000 iterations)
 * - Bytes `21..32`: 12-byte random GCM IV
 * - Bytes `33..EOF`: AES-256-GCM ciphertext (`AES/GCM/NoPadding`, 128-bit auth tag)
 */
class VaultBackupManager(
    private val repository: VaultRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val secureRandom: SecureRandom = SecureRandom()
) {

    private data class BackupManifestEntry(
        val entryName: String,
        val originalName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val addedAt: Long,
        val folderName: String? = null,
        val isNote: Boolean = false
    )

    private data class DuplicateSignature(
        val originalName: String,
        val mimeType: String,
        val fileSizeBytes: Long,
        val createdAt: Long,
        val isNote: Boolean
    )

    /**
     * Decrypts all vault items into an in-memory ZIP with `manifest.json`, derives a 256-bit
     * backup key from [passphrase], encrypts with AES-256-GCM, and writes the `.gbox` envelope
     * directly to [outputStream] without creating plaintext cache files.
     */
    suspend fun exportBackup(
        passphrase: CharArray,
        outputStream: OutputStream,
        isDecoy: Boolean = false
    ): BackupExportResult = withContext(ioDispatcher) {
        require(passphrase.isNotEmpty()) { "Backup passphrase must not be empty." }

        val items = repository.getVaultFilesSnapshot(isDecoy = isDecoy)
            .filter { it.deletedAt == null }
        val zipBuffer = ByteArrayOutputStream()
        val manifestItems = JSONArray()

        ZipOutputStream(zipBuffer).use { zipOut ->
            items.forEachIndexed { index, entity ->
                val entryName = "$ITEMS_ZIP_PREFIX${index}_${sanitizeEntrySegment(entity.id)}"
                val decryptedBytes = repository.decryptDocumentBytes(entity.id, isDecoy = isDecoy)
                try {
                    zipOut.putNextEntry(ZipEntry(entryName))
                    zipOut.write(decryptedBytes)
                    zipOut.closeEntry()

                    manifestItems.put(
                        JSONObject().apply {
                            put("entryName", entryName)
                            put("originalName", entity.originalName)
                            put("mimeType", entity.mimeType)
                            put("sizeBytes", decryptedBytes.size.toLong())
                            put("addedAt", entity.createdAt)
                            if (!entity.folderName.isNullOrBlank()) {
                                put("folderName", entity.folderName)
                            }
                            put("isNote", entity.isNote)
                        }
                    )
                } finally {
                    decryptedBytes.fill(0)
                }
            }

            val manifestJson = JSONObject().apply {
                put("version", FORMAT_VERSION.toInt())
                put("exportedAt", System.currentTimeMillis())
                put("items", manifestItems)
            }.toString().toByteArray(Charsets.UTF_8)

            try {
                zipOut.putNextEntry(ZipEntry(MANIFEST_ENTRY_NAME))
                zipOut.write(manifestJson)
                zipOut.closeEntry()
            } finally {
                manifestJson.fill(0)
            }
        }

        val plaintextZip = zipBuffer.toByteArray()
        val salt = ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }

        val keySpec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, AES_KEY_SIZE_BITS)
        var derivedKeyBytes: ByteArray? = null
        try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            derivedKeyBytes = factory.generateSecret(keySpec).encoded
            val aesKey = SecretKeySpec(derivedKeyBytes, "AES")

            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            }
            val ciphertext = cipher.doFinal(plaintextZip)

            outputStream.write(MAGIC_BYTES)
            outputStream.write(FORMAT_VERSION.toInt())
            outputStream.write(salt)
            outputStream.write(iv)
            outputStream.write(ciphertext)
            outputStream.flush()

            val totalWritten = HEADER_SIZE_BYTES.toLong() + ciphertext.size.toLong()
            BackupExportResult(
                exportedCount = items.size,
                totalEncryptedBytes = totalWritten
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Failed to encrypt .gbox backup: ${e.message}", e)
        } finally {
            plaintextZip.fill(0)
            keySpec.clearPassword()
            derivedKeyBytes?.fill(0)
        }
    }

    /**
     * Validates the `.gbox` header, authenticates & decrypts with [passphrase], unpacks
     * `manifest.json` strictly in memory, and re-encrypts non-duplicate items into the local
     * Android Keystore vault without touching `cacheDir`.
     */
    suspend fun importBackup(
        passphrase: CharArray,
        inputStream: InputStream,
        isDecoy: Boolean = false
    ): BackupImportResult = withContext(ioDispatcher) {
        if (passphrase.isEmpty()) {
            throw InvalidBackupPassphraseException("Backup passphrase must not be empty.")
        }

        val envelopeBytes = inputStream.readBytes()
        if (envelopeBytes.size < HEADER_SIZE_BYTES) {
            throw CorruptedBackupException("Backup file is truncated or missing GBOX header.")
        }

        for (i in MAGIC_BYTES.indices) {
            if (envelopeBytes[i] != MAGIC_BYTES[i]) {
                throw CorruptedBackupException("Invalid backup format: missing 'GBOX' magic header.")
            }
        }

        val version = envelopeBytes[MAGIC_BYTES.size]
        if (version != FORMAT_VERSION) {
            throw CorruptedBackupException("Unsupported .gbox backup version: ${version.toInt() and 0xFF}.")
        }

        val saltStart = MAGIC_BYTES.size + 1
        val ivStart = saltStart + SALT_LENGTH_BYTES
        val ciphertextStart = ivStart + IV_LENGTH_BYTES
        val ciphertextLength = envelopeBytes.size - ciphertextStart
        if (ciphertextLength < GCM_TAG_LENGTH_BYTES) {
            throw CorruptedBackupException("Corrupted .gbox backup: missing GCM authentication tag.")
        }

        val salt = envelopeBytes.copyOfRange(saltStart, ivStart)
        val iv = envelopeBytes.copyOfRange(ivStart, ciphertextStart)
        val ciphertext = envelopeBytes.copyOfRange(ciphertextStart, envelopeBytes.size)

        val keySpec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, AES_KEY_SIZE_BITS)
        var derivedKeyBytes: ByteArray? = null
        var plaintextZip: ByteArray? = null

        try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            derivedKeyBytes = factory.generateSecret(keySpec).encoded
            val aesKey = SecretKeySpec(derivedKeyBytes, "AES")

            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            }
            plaintextZip = try {
                cipher.doFinal(ciphertext)
            } catch (e: AEADBadTagException) {
                throw InvalidBackupPassphraseException(
                    "Incorrect backup passphrase or corrupted .gbox payload.",
                    e
                )
            } catch (e: GeneralSecurityException) {
                throw CorruptedBackupException("Failed to decrypt .gbox payload: ${e.message}", e)
            }

            unpackAndRestoreEntries(plaintextZip, isDecoy = isDecoy)
        } catch (e: CancellationException) {
            throw e
        } catch (e: VaultBackupException) {
            throw e
        } catch (t: Throwable) {
            throw CorruptedBackupException("Malformed .gbox backup archive: ${t.message}", t)
        } finally {
            plaintextZip?.fill(0)
            keySpec.clearPassword()
            derivedKeyBytes?.fill(0)
        }
    }

    private suspend fun unpackAndRestoreEntries(
        zipBytes: ByteArray,
        isDecoy: Boolean
    ): BackupImportResult {
        var manifestBytes: ByteArray? = null
        val payloadByEntry = mutableMapOf<String, ByteArray>()

        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zipIn ->
                var entryCount = 0
                while (true) {
                    val entry = zipIn.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw CorruptedBackupException("Backup archive exceeded maximum allowed entries.")
                    }
                    if (!entry.isDirectory) {
                        val content = readBoundedZipEntry(zipIn)
                        if (entry.name == MANIFEST_ENTRY_NAME) {
                            manifestBytes = content
                        } else {
                            payloadByEntry[entry.name] = content
                        }
                    }
                    zipIn.closeEntry()
                }
            }

            val rawManifest = manifestBytes
                ?: throw CorruptedBackupException("Backup archive missing $MANIFEST_ENTRY_NAME.")

            val manifestEntries = parseManifestEntries(rawManifest)
            val existingSignatures = repository.getVaultFilesSnapshot(isDecoy = isDecoy)
                .mapTo(mutableSetOf()) { it.toDuplicateSignature() }

            var imported = 0
            var skipped = 0

            for (entry in manifestEntries) {
                val payload = payloadByEntry[entry.entryName]
                    ?: throw CorruptedBackupException("Missing encrypted payload for '${entry.originalName}'.")

                if (entry.sizeBytes >= 0L && payload.size.toLong() != entry.sizeBytes) {
                    throw CorruptedBackupException("Size mismatch for '${entry.originalName}' in backup.")
                }

                val sig = DuplicateSignature(
                    originalName = entry.originalName,
                    mimeType = entry.mimeType,
                    fileSizeBytes = payload.size.toLong(),
                    createdAt = entry.addedAt,
                    isNote = entry.isNote
                )
                if (sig in existingSignatures) {
                    skipped++
                    continue
                }

                val saved = repository.importDecryptedBytes(
                    originalName = entry.originalName,
                    mimeType = entry.mimeType,
                    payload = payload,
                    createdAt = entry.addedAt,
                    folderName = entry.folderName,
                    isNote = entry.isNote,
                    isDecoy = isDecoy
                )
                existingSignatures.add(saved.toDuplicateSignature())
                imported++
            }

            return BackupImportResult(
                importedCount = imported,
                skippedCount = skipped,
                totalInBackup = manifestEntries.size
            )
        } finally {
            manifestBytes?.fill(0)
            payloadByEntry.values.forEach { it.fill(0) }
        }
    }

    private fun parseManifestEntries(manifestBytes: ByteArray): List<BackupManifestEntry> {
        val root = runCatching { JSONObject(manifestBytes.toString(Charsets.UTF_8)) }.getOrElse {
            throw CorruptedBackupException("Invalid JSON inside $MANIFEST_ENTRY_NAME.", it)
        }
        val items = root.optJSONArray("items")
            ?: throw CorruptedBackupException("Backup manifest missing 'items' array.")

        val parsed = ArrayList<BackupManifestEntry>(items.length())
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i)
                ?: throw CorruptedBackupException("Malformed manifest item at index $i.")
            val entryName = obj.optString("entryName", "")
            val originalName = obj.optString("originalName", "")
            if (entryName.isBlank() || originalName.isBlank()) {
                throw CorruptedBackupException("Incomplete manifest item metadata at index $i.")
            }
            val rawFolder = if (obj.has("folderName") && !obj.isNull("folderName")) {
                obj.optString("folderName", "").trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            parsed.add(
                BackupManifestEntry(
                    entryName = entryName,
                    originalName = originalName,
                    mimeType = obj.optString("mimeType", "application/octet-stream"),
                    sizeBytes = obj.optLong("sizeBytes", -1L),
                    addedAt = obj.optLong("addedAt", System.currentTimeMillis()),
                    folderName = rawFolder,
                    isNote = obj.optBoolean("isNote", false)
                )
            )
        }
        return parsed
    }

    private fun readBoundedZipEntry(zipIn: ZipInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(ZIP_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = zipIn.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_SINGLE_ENTRY_BYTES) {
                throw CorruptedBackupException("Backup entry exceeds maximum supported size.")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun VaultFileEntity.toDuplicateSignature(): DuplicateSignature = DuplicateSignature(
        originalName = originalName,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        createdAt = createdAt,
        isNote = isNote
    )

    private fun sanitizeEntrySegment(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.ifBlank { "item" }
    }

    companion object {
        val MAGIC_BYTES = byteArrayOf(
            'G'.code.toByte(),
            'B'.code.toByte(),
            'O'.code.toByte(),
            'X'.code.toByte()
        )
        const val FORMAT_VERSION: Byte = 0x01
        const val SALT_LENGTH_BYTES = 16
        const val IV_LENGTH_BYTES = 12
        const val GCM_TAG_LENGTH_BITS = 128
        const val GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8
        const val HEADER_SIZE_BYTES = 4 + 1 + SALT_LENGTH_BYTES + IV_LENGTH_BYTES

        const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val PBKDF2_ITERATIONS = 100_000
        const val AES_KEY_SIZE_BITS = 256
        const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"

        const val MANIFEST_ENTRY_NAME = "manifest.json"
        private const val ITEMS_ZIP_PREFIX = "items/"
        private const val ZIP_BUFFER_SIZE = 8192
        private const val MAX_ZIP_ENTRIES = 10_000
        private const val MAX_SINGLE_ENTRY_BYTES = 128L * 1024L * 1024L
    }
}
