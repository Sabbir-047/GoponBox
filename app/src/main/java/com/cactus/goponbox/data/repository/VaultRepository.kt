package com.cactus.goponbox.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.cactus.goponbox.data.db.BreakInLogEntity
import com.cactus.goponbox.data.db.FolderEntity
import com.cactus.goponbox.data.db.VaultDao
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.security.CryptoEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Result of encrypting and storing an imported document, including whether the original source
 * file was deleted automatically or requires a system confirmation prompt.
 */
data class ImportOutcome(
    val document: VaultFileEntity,
    val sourceDeleted: Boolean,
    val pendingMediaDeleteUri: Uri? = null
)

/**
 * Seekable read-only PDF file descriptor backed by an ephemeral private file under
 * `cacheDir/viewer_ephemeral`. Closing guarantees immediate descriptor closure and file wipe.
 */
class EphemeralPdfSession(
    val file: File,
    val descriptor: ParcelFileDescriptor,
    private val onClose: ((EphemeralPdfSession) -> Unit)? = null
) : Closeable {
    override fun close() {
        onClose?.invoke(this)
        runCatching { descriptor.close() }
        runCatching {
            if (file.exists()) {
                file.delete()
            }
            file.parentFile
                ?.takeIf { it.name == VaultRepository.VIEWER_EPHEMERAL_DIR }
                ?.let { dir ->
                    if (dir.listFiles()?.isEmpty() == true) {
                        dir.delete()
                    }
                }
        }
    }
}

/**
 * Coordinates zero-permission Storage Access Framework (SAF) ingestion, AES-256-GCM
 * stream encryption into app-private storage, ephemeral cache decryption via `FileProvider`,
 * source cleanup, decrypted restore export, and Room metadata persistence.
 */
class VaultRepository internal constructor(
    context: Context,
    private val vaultDao: VaultDao,
    private val cryptoEngine: CryptoEngine = CryptoEngine(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val fileUriResolver: ((File) -> Uri)? = null
) {

    constructor(
        context: Context,
        vaultDao: VaultDao,
        cryptoEngine: CryptoEngine = CryptoEngine(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(context, vaultDao, cryptoEngine, ioDispatcher, null)

    private val appContext: Context = context.applicationContext
    private val securityPrefs = appContext.getSharedPreferences(SECURITY_PREFS_NAME, Context.MODE_PRIVATE)
    private val vaultBlobsDir: File = File(appContext.filesDir, VAULT_BLOBS_DIR)
    private val tempDecryptedDir: File = File(appContext.cacheDir, DECRYPTED_TEMP_DIR)
    private val viewerEphemeralDir: File = File(appContext.cacheDir, VIEWER_EPHEMERAL_DIR)
    private val openPdfSessions = mutableSetOf<EphemeralPdfSession>()
    private val recoveryMutex = Mutex()

    /**
     * Returns whether Face-Down Panic Lock is enabled (`true` by default).
     */
    fun isPanicLockEnabled(): Boolean = securityPrefs.getBoolean(KEY_PANIC_LOCK_ENABLED, true)

    /**
     * Persists the user's Face-Down Panic Lock preference cleanly across restarts.
     */
    fun setPanicLockEnabled(enabled: Boolean) {
        securityPrefs.edit().putBoolean(KEY_PANIC_LOCK_ENABLED, enabled).commit()
    }

    /**
     * Returns whether Screen Protection (`FLAG_SECURE`) is enabled (`true` by default).
     */
    fun isScreenProtectionEnabled(): Boolean =
        securityPrefs.getBoolean(KEY_SCREEN_PROTECTION_ENABLED, true)

    /**
     * Persists the user's live Screen Protection (`FLAG_SECURE`) preference cleanly.
     */
    fun setScreenProtectionEnabled(enabled: Boolean) {
        securityPrefs.edit().putBoolean(KEY_SCREEN_PROTECTION_ENABLED, enabled).commit()
    }

    /**
     * Returns whether automatic front-camera Intruder Selfie capture is enabled (`false` by default).
     */
    fun isIntruderSnapEnabled(): Boolean =
        securityPrefs.getBoolean(KEY_INTRUDER_SNAP_ENABLED, false)

    /**
     * Persists the user's Intruder Selfie preference across restarts.
     */
    fun setIntruderSnapEnabled(enabled: Boolean) {
        securityPrefs.edit().putBoolean(KEY_INTRUDER_SNAP_ENABLED, enabled).commit()
    }

    /**
     * Returns whether the Home Grid View layout is enabled (`false` by default).
     */
    fun isGridViewEnabled(): Boolean =
        securityPrefs.getBoolean(KEY_GRID_VIEW_ENABLED, false)

    /**
     * Persists the user's Home Grid / List View preference cleanly across restarts.
     */
    fun setGridViewEnabled(enabled: Boolean) {
        securityPrefs.edit().putBoolean(KEY_GRID_VIEW_ENABLED, enabled).commit()
    }

    internal fun applicationContext(): Context = appContext

    /**
     * Records a failed vault PIN attempt in the Room break-in audit log and returns the new row ID.
     */
    suspend fun recordFailedPinAttempt(
        consecutiveFailures: Int,
        triggeredLockout: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ): Long = withContext(ioDispatcher) {
        vaultDao.insertBreakInLog(
            BreakInLogEntity(
                timestamp = timestampMs,
                consecutiveFailures = consecutiveFailures,
                triggeredLockout = triggeredLockout,
                vaultFileId = null
            )
        )
    }

    /**
     * Encrypts [jpegBytes] directly into the primary vault (`isDecoy = false`) without touching
     * `cacheDir`, attaches the resulting document ID to [logId], and zeroes [jpegBytes] in
     * `finally`.
     */
    suspend fun attachIntruderPhotoToLog(
        logId: Long,
        jpegBytes: ByteArray
    ): Result<VaultFileEntity> = withContext(ioDispatcher) {
        try {
            require(logId > 0L) { "Invalid break-in log ID: $logId" }
            require(jpegBytes.isNotEmpty()) { "Captured intruder JPEG buffer is empty." }
            val timestamp = System.currentTimeMillis()
            val fileName = "Intruder_Snap_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestamp))}.jpg"
            createFolder(INTRUDER_SNAPS_FOLDER, isDecoy = false).getOrThrow()
            val saved = importDecryptedBytes(
                originalName = fileName,
                mimeType = "image/jpeg",
                payload = jpegBytes,
                createdAt = timestamp,
                folderName = INTRUDER_SNAPS_FOLDER,
                isNote = false,
                isDecoy = false
            )
            vaultDao.updateBreakInLogVaultFileId(logId = logId, vaultFileId = saved.id)
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            jpegBytes.fill(0)
        }
    }

    /**
     * Observes break-in audit log entries ordered newest-first.
     */
    fun observeBreakInLogs(): Flow<List<BreakInLogEntity>> = vaultDao.observeBreakInLogs()

    /**
     * Deletes all recorded entries from the break-in audit log table.
     */
    suspend fun clearBreakInLogs() = withContext(ioDispatcher) {
        vaultDao.clearBreakInLogs()
    }

    /**
     * Observes encrypted vault items ordered newest-first, strictly scoped by [isDecoy].
     */
    fun observeVaultFiles(isDecoy: Boolean = false): Flow<List<VaultFileEntity>> =
        vaultDao.observeFilesByMode(isDecoy)

    /**
     * Observes encrypted Recycle Bin entries ordered newest-deleted first, strictly scoped by [isDecoy].
     */
    fun observeTrashedFiles(isDecoy: Boolean = false): Flow<List<VaultFileEntity>> =
        vaultDao.observeTrashedFiles(isDecoy)

    /**
     * Observes folder names strictly scoped to [isDecoy] so real folders never appear in decoy mode.
     */
    fun observeFolderNames(isDecoy: Boolean = false): Flow<List<String>> =
        vaultDao.observeFolderNames(isDecoy)

    /**
     * Creates a persistent empty vault folder in primary storage (`isDecoy = false`) without
     * modifying any existing file rows.
     */
    suspend fun createFolder(folderName: String, isDecoy: Boolean = false): Result<String> = withContext(ioDispatcher) {
        try {
            val normalized = normalizeFolderName(folderName)
                ?: throw IllegalArgumentException("Folder name must not be empty.")
            if (!isDecoy) {
                vaultDao.insertFolder(FolderEntity(name = normalized, createdAt = System.currentTimeMillis()))
            }
            Result.success(normalized)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Renames a folder across both persisted `vault_folders` (primary mode) and any assigned
     * files/notes scoped to [isDecoy].
     */
    suspend fun renameFolder(
        oldName: String,
        newName: String,
        isDecoy: Boolean = false
    ): Result<String> = withContext(ioDispatcher) {
        try {
            val normalizedOld = normalizeFolderName(oldName)
                ?: throw IllegalArgumentException("Source folder name must not be empty.")
            val normalizedNew = normalizeFolderName(newName)
                ?: throw IllegalArgumentException("New folder name must not be empty.")
            require(normalizedOld != normalizedNew) { "Folder name is unchanged." }

            if (!isDecoy) {
                vaultDao.insertFolder(FolderEntity(name = normalizedNew, createdAt = System.currentTimeMillis()))
                vaultDao.renameFileFoldersByMode(normalizedOld, normalizedNew, isDecoy = false)
                vaultDao.deleteFolder(normalizedOld)
            } else {
                vaultDao.renameFileFoldersByMode(normalizedOld, normalizedNew, isDecoy = true)
            }
            Result.success(normalizedNew)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Deletes a folder definition (primary mode) and unfiles any items inside it so encrypted
     * files and notes remain intact in the vault.
     */
    suspend fun deleteFolder(
        folderName: String,
        isDecoy: Boolean = false
    ): Result<Unit> = withContext(ioDispatcher) {
        try {
            val normalized = normalizeFolderName(folderName)
                ?: throw IllegalArgumentException("Folder name must not be empty.")
            vaultDao.renameFileFoldersByMode(normalized, null, isDecoy = isDecoy)
            if (!isDecoy) {
                vaultDao.deleteFolder(normalized)
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Returns a point-in-time snapshot of vault entries for [isDecoy] on [ioDispatcher].
     */
    suspend fun getVaultFilesSnapshot(isDecoy: Boolean = false): List<VaultFileEntity> = withContext(ioDispatcher) {
        vaultDao.observeFilesByMode(isDecoy).first()
    }

    /**
     * Encrypts raw decrypted [payload] directly into `filesDir/vault_blobs/<id>.dat` under the
     * device Keystore master key and persists Room metadata without touching `cacheDir`.
     */
    suspend fun importDecryptedBytes(
        originalName: String,
        mimeType: String,
        payload: ByteArray,
        createdAt: Long = System.currentTimeMillis(),
        folderName: String? = null,
        isNote: Boolean = false,
        isDecoy: Boolean = false
    ): VaultFileEntity = withContext(ioDispatcher) {
        var blobFile: File? = null
        try {
            val id = UUID.randomUUID().toString()
            val encryptedFileName = "$id.dat"
            val targetBlob = File(vaultBlobsDir, encryptedFileName)
            blobFile = targetBlob

            writeEncryptedBlobFromBytes(targetBlob, payload)

            val resolvedName = if (isNote) {
                sanitizeNoteTitle(originalName)
            } else {
                sanitizeFileName(originalName)
            }
            val resolvedMime = if (isNote) {
                NOTE_MIME_TYPE
            } else {
                mimeType.trim().ifBlank { DEFAULT_MIME_TYPE }
            }
            val normalizedFolder = normalizeFolderName(folderName)
            val entity = VaultFileEntity(
                id = id,
                originalName = resolvedName,
                mimeType = resolvedMime,
                encryptedFileName = encryptedFileName,
                fileSizeBytes = payload.size.toLong(),
                createdAt = createdAt,
                sourceUri = null,
                folderName = normalizedFolder,
                isNote = isNote,
                isDecoy = isDecoy
            )
            ensureFolderPersisted(normalizedFolder, createdAt, isDecoy)
            vaultDao.insertFile(entity)
            entity
        } catch (t: Throwable) {
            blobFile?.let { runCatching { if (it.exists()) it.delete() } }
            throw t
        }
    }

    /**
     * Encrypts a UTF-8 private note directly into `filesDir/vault_blobs/<id>.dat` via AES-256-GCM,
     * persists Room metadata scoped to [isDecoy], and zeroes the transient plaintext byte array.
     */
    suspend fun createEncryptedNote(
        title: String,
        content: String,
        folderName: String? = null,
        isDecoy: Boolean = false
    ): Result<VaultFileEntity> = withContext(ioDispatcher) {
        val payload = content.toByteArray(Charsets.UTF_8)
        var blobFile: File? = null
        try {
            val normalizedTitle = sanitizeNoteTitle(title)
            val normalizedFolder = normalizeFolderName(folderName)

            val id = UUID.randomUUID().toString()
            val encryptedFileName = "$id.dat"
            val targetBlob = File(vaultBlobsDir, encryptedFileName)
            blobFile = targetBlob

            writeEncryptedBlobFromBytes(targetBlob, payload)

            val entity = VaultFileEntity(
                id = id,
                originalName = normalizedTitle,
                mimeType = NOTE_MIME_TYPE,
                encryptedFileName = encryptedFileName,
                fileSizeBytes = payload.size.toLong(),
                createdAt = System.currentTimeMillis(),
                sourceUri = null,
                folderName = normalizedFolder,
                isNote = true,
                isDecoy = isDecoy
            )
            ensureFolderPersisted(normalizedFolder, entity.createdAt, isDecoy)
            vaultDao.insertFile(entity)
            Result.success(entity)
        } catch (t: Throwable) {
            blobFile?.let { runCatching { if (it.exists()) it.delete() } }
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            payload.fill(0)
        }
    }

    /**
     * Re-encrypts an edited private note identified by [documentId], updates Room metadata, and
     * zeroes transient plaintext bytes immediately after encryption.
     */
    suspend fun updateEncryptedNote(
        documentId: String,
        title: String,
        content: String,
        folderName: String? = null,
        isDecoy: Boolean? = null
    ): Result<VaultFileEntity> = withContext(ioDispatcher) {
        val payload = content.toByteArray(Charsets.UTF_8)
        try {
            val existing = requireAuthorizedEntity(documentId, isDecoy)
            require(existing.isNote) {
                "Only encrypted private notes can be edited."
            }

            val normalizedTitle = sanitizeNoteTitle(title)
            val normalizedFolder = normalizeFolderName(folderName)
            val targetBlob = File(vaultBlobsDir, existing.encryptedFileName)

            replaceEncryptedBlobAtomically(targetBlob, payload)

            ensureFolderPersisted(normalizedFolder, isDecoy = existing.isDecoy)
            val updatedCount = vaultDao.updateNoteMetadata(
                id = documentId,
                originalName = normalizedTitle,
                fileSizeBytes = payload.size.toLong(),
                folderName = normalizedFolder
            )
            if (updatedCount <= 0) {
                throw NoSuchElementException("Vault note disappeared before metadata update: $documentId")
            }

            val itemTempDir = File(tempDecryptedDir, existing.id)
            if (itemTempDir.exists()) {
                itemTempDir.deleteRecursively()
            }

            val updated = existing.copy(
                originalName = normalizedTitle,
                fileSizeBytes = payload.size.toLong(),
                folderName = normalizedFolder
            )
            Result.success(updated)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        } finally {
            payload.fill(0)
        }
    }

    /**
     * Assigns or clears ([folderName] == `null`) the vault folder label for [documentId].
     */
    suspend fun updateItemFolder(
        documentId: String,
        folderName: String?,
        isDecoy: Boolean? = null
    ): Result<String?> = withContext(ioDispatcher) {
        try {
            val normalized = normalizeFolderName(folderName)
            val updatedRows = if (isDecoy != null) {
                vaultDao.updateFolderNameByMode(documentId, normalized, isDecoy)
            } else {
                vaultDao.updateFolderName(documentId, normalized)
            }
            if (updatedRows <= 0) {
                throw NoSuchElementException("Vault entry not found for id: $documentId")
            }
            val effectiveIsDecoy = isDecoy ?: (vaultDao.getFileById(documentId)?.isDecoy == true)
            ensureFolderPersisted(normalized, isDecoy = effectiveIsDecoy)
            Result.success(normalized)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Scans `filesDir/vault_blobs` for encrypted `*.dat` files that are not yet tracked in
     * `vault_files`, verifies decryption with the active device Keystore key, infers content type
     * from magic bytes without writing temp files to disk, and re-indexes recovered entries.
     *
     * Recovery runs strictly in normal/primary mode (`isDecoy == false`) so unindexed primary-vault
     * blobs never leak into an unlocked decoy session.
     */
    suspend fun recoverOrphanedBlobs(isDecoy: Boolean = false): Int = withContext(ioDispatcher) {
        if (isDecoy) {
            return@withContext 0
        }
        recoveryMutex.withLock {
            if (!vaultBlobsDir.exists() || !vaultBlobsDir.isDirectory) {
                return@withLock 0
            }

            val trackedFileNames = vaultDao.getAllEncryptedFileNames().toHashSet()
            val trackedBlobIds = vaultDao.getAllTrackedBlobIds().toHashSet()
            val untrackedBlobs = vaultBlobsDir.listFiles()
                ?.filter { candidate ->
                    val stem = candidate.name.removeSuffix(".dat").removeSuffix(".DAT")
                    candidate.isFile &&
                        candidate.name.endsWith(".dat", ignoreCase = true) &&
                        !candidate.name.endsWith(".tmp", ignoreCase = true) &&
                        candidate.name !in trackedFileNames &&
                        stem !in trackedBlobIds
                }
                ?.sortedWith(compareBy<File>({ it.lastModified() }, { it.name }))
                .orEmpty()

            var recoveredCount = 0
            for (blob in untrackedBlobs) {
                var decryptedBytes: ByteArray? = null
                try {
                    val out = ByteArrayOutputStream()
                    blob.inputStream().use { input ->
                        cryptoEngine.decryptStream(input, out)
                    }
                    val bytes = out.toByteArray()
                    decryptedBytes = bytes

                    val (mimeType, extension) = inferRecoveredType(bytes)
                    val baseStem = blob.name.removeSuffix(".dat").removeSuffix(".DAT")
                    val shortId = baseStem
                        .replace(Regex("[^A-Za-z0-9_-]"), "")
                        .take(8)
                        .ifEmpty { UUID.randomUUID().toString().replace("-", "").take(8) }
                    val entityId = if (baseStem.isNotBlank() && vaultDao.getFileById(baseStem) == null) {
                        baseStem
                    } else {
                        UUID.randomUUID().toString()
                    }
                    val timestamp = blob.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()

                    val entity = VaultFileEntity(
                        id = entityId,
                        originalName = "Recovered_$shortId.$extension",
                        mimeType = mimeType,
                        encryptedFileName = blob.name,
                        fileSizeBytes = bytes.size.toLong(),
                        createdAt = timestamp,
                        sourceUri = null,
                        folderName = null,
                        isNote = false,
                        isDecoy = false
                    )
                    vaultDao.insertFile(entity)
                    trackedFileNames.add(blob.name)
                    recoveredCount++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Ignore unreadable/tampered/foreign-key blobs so vault unlock never fails.
                } finally {
                    decryptedBytes?.fill(0)
                }
            }
            recoveredCount
        }
    }

    /**
     * Encrypts and stores [uri], verifies the `.dat` blob and Room persistence, and then
     * attempts to delete the original source document off the main thread.
     */
    suspend fun importDocument(
        uri: Uri,
        displayNameOverride: String? = null,
        isDecoy: Boolean = false,
        folderName: String? = null
    ): Result<ImportOutcome> = withContext(ioDispatcher) {
        var blobFile: File? = null
        try {
            val contentResolver = appContext.contentResolver
            val (resolvedName, _) = resolveMetadata(uri, displayNameOverride)
            val mimeType = runCatching { contentResolver.getType(uri) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_MIME_TYPE

            val rawInput = contentResolver.openInputStream(uri)
                ?: throw FileNotFoundException("Unable to open input stream for URI: $uri")

            if (!vaultBlobsDir.exists() && !vaultBlobsDir.mkdirs()) {
                rawInput.close()
                throw IllegalStateException("Failed to create private vault directory.")
            }

            val id = UUID.randomUUID().toString()
            val encryptedFileName = "$id.dat"
            val targetBlob = File(vaultBlobsDir, encryptedFileName)
            blobFile = targetBlob

            val countingInput = CountingInputStream(rawInput)
            countingInput.use { input ->
                targetBlob.outputStream().use { output ->
                    cryptoEngine.encryptStream(input, output)
                }
            }

            val minEncryptedBytes = CryptoEngine.HEADER_SIZE_BYTES + GCM_TAG_LENGTH_BYTES
            if (!targetBlob.exists() || targetBlob.length() < minEncryptedBytes) {
                throw IllegalStateException("Encrypted vault blob verification failed.")
            }

            val createdAt = System.currentTimeMillis()
            val normalizedFolder = normalizeFolderName(folderName)
            val entity = VaultFileEntity(
                id = id,
                originalName = resolvedName,
                mimeType = mimeType,
                encryptedFileName = encryptedFileName,
                fileSizeBytes = countingInput.bytesRead,
                createdAt = createdAt,
                sourceUri = uri.toString(),
                folderName = normalizedFolder,
                isDecoy = isDecoy
            )
            ensureFolderPersisted(normalizedFolder, createdAt, isDecoy)
            vaultDao.insertFile(entity)

            val sourceDeleted = tryDeleteSourceDocument(contentResolver, uri)
            val pendingMediaDeleteUri = if (sourceDeleted) null else uri
            Result.success(
                ImportOutcome(
                    document = entity,
                    sourceDeleted = sourceDeleted,
                    pendingMediaDeleteUri = pendingMediaDeleteUri
                )
            )
        } catch (t: Throwable) {
            blobFile?.let { runCatching { if (it.exists()) it.delete() } }
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Convenience wrapper returning only the persisted [VaultFileEntity] after [importDocument].
     */
    suspend fun importFromUri(
        uri: Uri,
        displayNameOverride: String? = null,
        isDecoy: Boolean = false,
        folderName: String? = null
    ): Result<VaultFileEntity> = importDocument(uri, displayNameOverride, isDecoy, folderName).map { it.document }

    /**
     * Decrypts [documentId] directly into [destinationUri] via `ContentResolver` without leaving
     * plaintext files in `cacheDir`, and removes the entry from the vault once export succeeds.
     */
    suspend fun exportDecryptedToUri(
        documentId: String,
        destinationUri: Uri,
        isDecoy: Boolean? = null
    ): Result<VaultFileEntity> = withContext(ioDispatcher) {
        try {
            val entity = requireAuthorizedEntity(documentId, isDecoy)

            val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
            if (!blobFile.exists()) {
                throw FileNotFoundException("Encrypted vault blob missing: ${entity.encryptedFileName}")
            }

            val outputStream = appContext.contentResolver.openOutputStream(destinationUri)
                ?: throw FileNotFoundException("Unable to open destination stream for URI: $destinationUri")

            blobFile.inputStream().use { input ->
                outputStream.use { output ->
                    cryptoEngine.decryptStream(input, output)
                }
            }

            if (blobFile.exists()) {
                blobFile.delete()
            }
            val itemTempDir = File(tempDecryptedDir, entity.id)
            if (itemTempDir.exists()) {
                itemTempDir.deleteRecursively()
            }
            deleteViewerEphemeralForDocument(entity.id)
            vaultDao.deleteFileById(entity.id)

            Result.success(entity)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Decrypts [documentId] directly into memory on [ioDispatcher] without writing plaintext files
     * to disk, suitable for in-app image, text, and [android.media.MediaDataSource] playback.
     */
    suspend fun decryptDocumentBytes(
        documentId: String,
        isDecoy: Boolean? = null
    ): ByteArray = withContext(ioDispatcher) {
        val entity = requireAuthorizedEntity(documentId, isDecoy)

        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        if (!blobFile.exists()) {
            throw FileNotFoundException("Encrypted vault blob missing: ${entity.encryptedFileName}")
        }

        val initialCapacity = entity.fileSizeBytes
            .coerceIn(0L, MAX_IN_MEMORY_HINT_BYTES.toLong())
            .toInt()
        val buffer = ByteArrayOutputStream(initialCapacity)
        blobFile.inputStream().use { input ->
            cryptoEngine.decryptStream(input, buffer)
        }
        buffer.toByteArray()
    }

    /**
     * Alias delegating to [decryptDocumentBytes] for in-memory preview and thumbnail decoding.
     */
    suspend fun readDecryptedBytes(
        documentId: String,
        isDecoy: Boolean? = null
    ): ByteArray = decryptDocumentBytes(documentId, isDecoy)

    /**
     * Decrypts a PDF document into a private ephemeral file inside `cacheDir/viewer_ephemeral`
     * (never exposed by `FileProvider`) and returns a seekable [EphemeralPdfSession].
     */
    suspend fun openEphemeralPdf(
        documentId: String,
        isDecoy: Boolean? = null
    ): EphemeralPdfSession = withContext(ioDispatcher) {
        var ephemeralFile: File? = null
        try {
            val entity = requireAuthorizedEntity(documentId, isDecoy)

            val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
            if (!blobFile.exists()) {
                throw FileNotFoundException("Encrypted vault blob missing: ${entity.encryptedFileName}")
            }

            if (!viewerEphemeralDir.exists() && !viewerEphemeralDir.mkdirs()) {
                throw IllegalStateException("Failed to create ephemeral PDF viewer directory.")
            }

            val safePrefix = sanitizeFileName(entity.id)
            val nonce = UUID.randomUUID().toString().take(8)
            val targetFile = File(viewerEphemeralDir, "${safePrefix}_$nonce.pdf")
            val canonicalParent = viewerEphemeralDir.canonicalPath + File.separator
            if (!targetFile.canonicalPath.startsWith(canonicalParent)) {
                throw SecurityException("Resolved ephemeral path escaped viewer_ephemeral directory.")
            }
            ephemeralFile = targetFile

            blobFile.inputStream().use { input ->
                targetFile.outputStream().use { output ->
                    cryptoEngine.decryptStream(input, output)
                }
            }

            val descriptor = ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val session = EphemeralPdfSession(
                file = targetFile,
                descriptor = descriptor,
                onClose = { closed ->
                    synchronized(openPdfSessions) {
                        openPdfSessions.remove(closed)
                    }
                }
            )
            synchronized(openPdfSessions) {
                openPdfSessions.add(session)
            }
            session
        } catch (t: Throwable) {
            ephemeralFile?.let { file ->
                runCatching {
                    if (file.exists()) file.delete()
                }
            }
            throw t
        }
    }

    /**
     * Decrypts the vault item matching [fileId] into `cacheDir/decrypted_temp/<id>/<sanitized_name>`
     * and returns a scoped `FileProvider` URI for ephemeral viewing.
     */
    suspend fun prepareTempDecryptedUri(
        fileId: String,
        isDecoy: Boolean? = null
    ): Result<Uri> = withContext(ioDispatcher) {
        var tempFile: File? = null
        try {
            val entity = requireAuthorizedEntity(fileId, isDecoy)

            val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
            if (!blobFile.exists()) {
                throw FileNotFoundException("Encrypted vault blob missing: ${entity.encryptedFileName}")
            }

            if (!tempDecryptedDir.exists() && !tempDecryptedDir.mkdirs()) {
                throw IllegalStateException("Failed to create temporary decrypted cache directory.")
            }

            val safeName = sanitizeFileName(entity.originalName)
            val itemTempDir = File(tempDecryptedDir, entity.id)
            if (!itemTempDir.exists() && !itemTempDir.mkdirs()) {
                throw IllegalStateException("Failed to create item temp directory.")
            }

            val destination = File(itemTempDir, safeName)
            val canonicalParent = itemTempDir.canonicalPath + File.separator
            if (!destination.canonicalPath.startsWith(canonicalParent)) {
                throw SecurityException("Resolved temp path escaped decrypted_temp directory.")
            }
            tempFile = destination

            blobFile.inputStream().use { input ->
                destination.outputStream().use { output ->
                    cryptoEngine.decryptStream(input, output)
                }
            }

            val providerAuthority = "${appContext.packageName}.fileprovider"
            val contentUri = fileUriResolver?.invoke(destination)
                ?: FileProvider.getUriForFile(appContext, providerAuthority, destination)
            Result.success(contentUri)
        } catch (t: Throwable) {
            tempFile?.let { file ->
                runCatching {
                    if (file.exists()) file.delete()
                    file.parentFile?.let { parent ->
                        if (parent != tempDecryptedDir && parent.listFiles()?.isEmpty() == true) {
                            parent.delete()
                        }
                    }
                }
            }
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Soft-deletes [fileId] into the 30-day encrypted Recycle Bin while keeping its encrypted `.dat`
     * blob intact in `filesDir/vault_blobs` and removing any plaintext cache preview.
     */
    suspend fun moveToTrash(
        fileId: String,
        isDecoy: Boolean? = null,
        deletedAt: Long = System.currentTimeMillis()
    ): Result<Unit> = withContext(ioDispatcher) {
        try {
            val entity = vaultDao.getFileById(fileId)
                ?: throw NoSuchElementException("Vault entry not found for id: $fileId")
            if (isDecoy != null && entity.isDecoy != isDecoy) {
                throw NoSuchElementException("Vault entry not found for id: $fileId")
            }

            val itemTempDir = File(tempDecryptedDir, entity.id)
            if (itemTempDir.exists()) {
                itemTempDir.deleteRecursively()
            }
            deleteViewerEphemeralForDocument(entity.id)
            vaultDao.updateDeletedAt(fileId = entity.id, deletedAt = deletedAt)
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Soft-deletes [fileId] to the 30-day Recycle Bin via [moveToTrash].
     */
    suspend fun deleteVaultFile(
        fileId: String,
        isDecoy: Boolean? = null
    ): Result<Unit> = moveToTrash(fileId = fileId, isDecoy = isDecoy)

    /**
     * Restores a soft-deleted item from the Recycle Bin back into active vault storage, verifying
     * [isDecoy] ownership and re-creating its [FolderEntity] if needed.
     */
    suspend fun restoreFromTrash(
        fileId: String,
        isDecoy: Boolean = false
    ): Result<VaultFileEntity> = withContext(ioDispatcher) {
        try {
            val entity = vaultDao.getFileById(fileId)
                ?: throw NoSuchElementException("Trashed entry not found for id: $fileId")
            if (entity.isDecoy != isDecoy || entity.deletedAt == null) {
                throw NoSuchElementException("Trashed entry not found for id: $fileId")
            }

            vaultDao.updateDeletedAt(fileId = fileId, deletedAt = null)
            val normalizedFolder = normalizeFolderName(entity.folderName)
            if (normalizedFolder != null && !isDecoy) {
                ensureFolderPersisted(normalizedFolder, isDecoy = false)
            }
            Result.success(entity.copy(deletedAt = null))
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Permanently deletes the encrypted `.dat` blob, temp preview files, and Room row for [fileId]
     * strictly within the [isDecoy] scope.
     */
    suspend fun permanentlyDeleteFile(
        fileId: String,
        isDecoy: Boolean = false
    ): Result<Unit> = withContext(ioDispatcher) {
        try {
            val entity = vaultDao.getFileById(fileId)
                ?: throw NoSuchElementException("Vault entry not found for id: $fileId")
            if (entity.isDecoy != isDecoy) {
                throw NoSuchElementException("Vault entry not found for id: $fileId")
            }

            deletePhysicalArtifacts(entity)
            vaultDao.deleteFileById(fileId)
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Permanently deletes all trashed entries and their encrypted `.dat` blobs for [isDecoy].
     */
    suspend fun emptyTrash(isDecoy: Boolean = false): Result<Int> = withContext(ioDispatcher) {
        try {
            val trashed = vaultDao.observeTrashedFiles(isDecoy).first()
            trashed.forEach { entity ->
                deletePhysicalArtifacts(entity)
                vaultDao.deleteFileById(entity.id)
            }
            Result.success(trashed.size)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Permanently deletes all trashed entries older than [TRASH_RETENTION_MILLIS] as of [now].
     */
    suspend fun purgeExpiredTrash(now: Long = System.currentTimeMillis()): Int = withContext(ioDispatcher) {
        val cutoff = now - TRASH_RETENTION_MILLIS
        val expired = vaultDao.getExpiredTrashedFiles(cutoff)
        expired.forEach { entity ->
            deletePhysicalArtifacts(entity)
            vaultDao.deleteFileById(entity.id)
        }
        expired.size
    }

    private fun deletePhysicalArtifacts(entity: VaultFileEntity) {
        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        if (blobFile.exists()) {
            blobFile.delete()
        }
        val itemTempDir = File(tempDecryptedDir, entity.id)
        if (itemTempDir.exists()) {
            itemTempDir.deleteRecursively()
        }
        deleteViewerEphemeralForDocument(entity.id)
    }

    /**
     * Securely removes all ephemeral decrypted files inside `cacheDir/decrypted_temp` and
     * `cacheDir/viewer_ephemeral` without affecting encrypted blobs in `filesDir/vault_blobs`.
     */
    suspend fun clearTempDecryptedFiles(): Result<Unit> = withContext(ioDispatcher) {
        try {
            if (tempDecryptedDir.exists()) {
                tempDecryptedDir.listFiles()?.forEach { child ->
                    child.deleteRecursively()
                }
            }
            clearViewerEphemeralInternal()
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Removes any ephemeral PDF files in `cacheDir/viewer_ephemeral`.
     */
    suspend fun clearViewerEphemeralFiles(): Result<Unit> = withContext(ioDispatcher) {
        try {
            clearViewerEphemeralInternal()
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    private fun clearViewerEphemeralInternal() {
        val activeSessions = synchronized(openPdfSessions) {
            openPdfSessions.toList().also { openPdfSessions.clear() }
        }
        activeSessions.forEach { session ->
            runCatching { session.close() }
        }
        if (viewerEphemeralDir.exists()) {
            viewerEphemeralDir.listFiles()?.forEach { child ->
                child.deleteRecursively()
            }
        }
    }

    private fun deleteViewerEphemeralForDocument(documentId: String) {
        val prefix = sanitizeFileName(documentId) + "_"
        val matchingSessions = synchronized(openPdfSessions) {
            openPdfSessions.filter { it.file.name.startsWith(prefix) }.also {
                openPdfSessions.removeAll(it.toSet())
            }
        }
        matchingSessions.forEach { session ->
            runCatching { session.close() }
        }
        if (!viewerEphemeralDir.exists()) return
        viewerEphemeralDir.listFiles()?.forEach { child ->
            if (child.name.startsWith(prefix)) {
                child.deleteRecursively()
            }
        }
    }

    /**
     * Resolves a SAF or MediaStore [uri] into a canonical [MediaStore] content URI suitable for
     * `MediaStore.createDeleteRequest` on Android 11+, or returns `null` if unsupported.
     */
    fun resolveMediaStoreUri(uri: Uri): Uri? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
        if (uri.authority == MediaStore.AUTHORITY) return uri

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolved = runCatching { MediaStore.getMediaUri(appContext, uri) }.getOrNull()
            if (resolved != null) return resolved
        }

        val isMediaDoc = uri.authority == MEDIA_DOCUMENTS_AUTHORITY &&
            (DocumentsContract.isDocumentUri(appContext, uri) || uri.pathSegments.firstOrNull() == "document")
        if (isMediaDoc) {
            val docId = runCatching {
                if (DocumentsContract.isDocumentUri(appContext, uri)) {
                    DocumentsContract.getDocumentId(uri)
                } else {
                    uri.pathSegments.getOrNull(1)
                }
            }.getOrNull() ?: return null
            val parts = docId.split(":", limit = 2)
            if (parts.size == 2) {
                val mediaId = parts[1].toLongOrNull() ?: return null
                val collectionUri = when (parts[0]) {
                    "image" -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    "video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    "document" -> MediaStore.Files.getContentUri("external")
                    else -> null
                } ?: return null
                return ContentUris.withAppendedId(collectionUri, mediaId)
            }
        }
        return null
    }

    internal fun openInputStream(uri: Uri): InputStream? =
        appContext.contentResolver.openInputStream(uri)

    internal fun openOutputStream(uri: Uri): OutputStream? =
        appContext.contentResolver.openOutputStream(uri)

    private fun tryDeleteSourceDocument(contentResolver: ContentResolver, uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) {
            return false
        }

        if (DocumentsContract.isDocumentUri(appContext, uri)) {
            val safDeleted = runCatching {
                DocumentsContract.deleteDocument(contentResolver, uri)
            }.getOrDefault(false)
            if (safDeleted) {
                return true
            }
        }

        return runCatching {
            contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    private fun resolveMetadata(uri: Uri, displayNameOverride: String?): Pair<String, Long?> {
        val overrideName = displayNameOverride?.trim()?.takeIf { it.isNotEmpty() }
        var queriedName: String? = null
        var queriedSize: Long? = null

        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        queriedName = cursor.getString(nameIndex)
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        queriedSize = cursor.getLong(sizeIndex)
                    }
                }
            }
        }

        val fallbackName = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: "vault_file_${System.currentTimeMillis()}"

        val finalName = sanitizeFileName(overrideName ?: queriedName ?: fallbackName)
        return finalName to queriedSize
    }

    private fun writeEncryptedBlobFromBytes(targetBlob: File, payload: ByteArray) {
        if (!vaultBlobsDir.exists() && !vaultBlobsDir.mkdirs()) {
            throw IllegalStateException("Failed to create private vault directory.")
        }

        ByteArrayInputStream(payload).use { input ->
            targetBlob.outputStream().use { output ->
                cryptoEngine.encryptStream(input, output)
            }
        }

        val minEncryptedBytes = CryptoEngine.HEADER_SIZE_BYTES + GCM_TAG_LENGTH_BYTES
        if (!targetBlob.exists() || targetBlob.length() < minEncryptedBytes) {
            throw IllegalStateException("Encrypted vault blob verification failed.")
        }
    }

    private fun replaceEncryptedBlobAtomically(targetBlob: File, payload: ByteArray) {
        val stagingBlob = File(vaultBlobsDir, "${targetBlob.name}.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            writeEncryptedBlobFromBytes(stagingBlob, payload)
            if (targetBlob.exists() && !targetBlob.delete()) {
                stagingBlob.copyTo(targetBlob, overwrite = true)
            } else if (!stagingBlob.renameTo(targetBlob)) {
                stagingBlob.copyTo(targetBlob, overwrite = true)
            }
        } finally {
            if (stagingBlob.exists()) {
                stagingBlob.delete()
            }
        }
    }

    private suspend fun requireAuthorizedEntity(id: String, isDecoy: Boolean?): VaultFileEntity {
        val entity = vaultDao.getFileById(id)
            ?: throw NoSuchElementException("Vault entry not found for id: $id")
        if (isDecoy != null && entity.isDecoy != isDecoy) {
            throw NoSuchElementException("Vault entry not found for id: $id")
        }
        return entity
    }

    private suspend fun ensureFolderPersisted(
        folderName: String?,
        createdAt: Long = System.currentTimeMillis(),
        isDecoy: Boolean = false
    ) {
        if (!isDecoy && folderName != null) {
            vaultDao.insertFolder(FolderEntity(name = folderName, createdAt = createdAt))
        }
    }

    internal fun inferRecoveredType(bytes: ByteArray): Pair<String, String> {
        return when {
            bytes.size >= 5 &&
                bytes[0] == '%'.code.toByte() &&
                bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'D'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[4] == '-'.code.toByte() -> "application/pdf" to "pdf"

            bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte() -> "image/jpeg" to "jpg"

            bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte() -> "image/png" to "png"

            bytes.size >= 12 &&
                bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte() -> "image/webp" to "webp"

            bytes.size >= 8 &&
                bytes[4] == 'f'.code.toByte() &&
                bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() &&
                bytes[7] == 'p'.code.toByte() -> "video/mp4" to "mp4"

            bytes.isNotEmpty() && isValidPrintableUtf8(bytes) -> "text/plain" to "txt"

            else -> DEFAULT_MIME_TYPE to "bin"
        }
    }

    private fun isValidPrintableUtf8(bytes: ByteArray): Boolean {
        val decoded = try {
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
        } catch (_: CharacterCodingException) {
            return false
        }
        for (i in 0 until decoded.length) {
            val ch = decoded[i]
            val code = ch.code
            if (code == 0x7F || ch == '\uFFFD') return false
            if (code < 0x20 && ch != '\t' && ch != '\n' && ch != '\r') return false
        }
        return true
    }

    internal fun sanitizeNoteTitle(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(Regex("[\\r\\n\\u0000]"), " ")
            .trim()
        require(cleaned.isNotEmpty()) { "Note title must not be empty." }
        return cleaned.take(MAX_NOTE_TITLE_LENGTH)
    }

    internal fun normalizeFolderName(rawFolder: String?): String? {
        val cleaned = rawFolder
            ?.replace(Regex("[\\r\\n\\u0000]"), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        require(!isVirtualFilterToken(cleaned)) {
            "Folder name '$cleaned' is reserved."
        }
        return cleaned.take(MAX_FOLDER_NAME_LENGTH)
    }

    internal fun sanitizeFileName(rawName: String): String {
        val leaf = rawName.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = leaf
            .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
            .trim()
            .trimStart('.')
        return cleaned.ifBlank { "decrypted_file" }
    }

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val value = super.read()
            if (value != -1) bytesRead++
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) bytesRead += count
            return count
        }
    }

    companion object {
        const val VAULT_BLOBS_DIR = "vault_blobs"
        const val DECRYPTED_TEMP_DIR = "decrypted_temp"
        const val VIEWER_EPHEMERAL_DIR = "viewer_ephemeral"
        const val NOTE_MIME_TYPE = "text/plain"
        const val NOTES_FILTER_TOKEN = "__NOTES__"
        const val IMAGES_FILTER_TOKEN = "__IMAGES__"
        const val VIDEOS_FILTER_TOKEN = "__VIDEOS__"
        const val AUDIO_FILTER_TOKEN = "__AUDIO__"
        const val DOCUMENTS_FILTER_TOKEN = "__DOCUMENTS__"
        val RESERVED_FILTER_TOKENS = setOf(
            NOTES_FILTER_TOKEN,
            IMAGES_FILTER_TOKEN,
            VIDEOS_FILTER_TOKEN,
            AUDIO_FILTER_TOKEN,
            DOCUMENTS_FILTER_TOKEN
        )

        fun isVirtualFilterToken(token: String?): Boolean =
            token != null && token in RESERVED_FILTER_TOKENS

        const val INTRUDER_SNAPS_FOLDER = "Intruder Snaps"
        const val TRASH_RETENTION_DAYS = 30
        const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
        const val TRASH_RETENTION_MILLIS = 30L * MILLIS_PER_DAY

        /**
         * Returns the remaining retention days (`0..30`) before a trashed item is auto-purged.
         */
        fun remainingTrashDays(deletedAt: Long, now: Long = System.currentTimeMillis()): Int {
            val remainingMs = (deletedAt + TRASH_RETENTION_MILLIS - now).coerceAtLeast(0L)
            if (remainingMs == 0L) return 0
            return ((remainingMs + MILLIS_PER_DAY - 1L) / MILLIS_PER_DAY)
                .toInt()
                .coerceIn(0, TRASH_RETENTION_DAYS)
        }
        private const val SECURITY_PREFS_NAME = "goponbox_security_prefs"
        private const val KEY_PANIC_LOCK_ENABLED = "panic_lock_enabled"
        private const val KEY_SCREEN_PROTECTION_ENABLED = "screen_protection_enabled"
        private const val KEY_INTRUDER_SNAP_ENABLED = "intruder_snap_enabled"
        private const val KEY_GRID_VIEW_ENABLED = "grid_view_enabled"
        private const val MAX_NOTE_TITLE_LENGTH = 120
        private const val MAX_FOLDER_NAME_LENGTH = 48
        private const val MAX_IN_MEMORY_HINT_BYTES = 16 * 1024 * 1024
        private const val DEFAULT_MIME_TYPE = "application/octet-stream"
        private const val GCM_TAG_LENGTH_BYTES = 16
        private const val MEDIA_DOCUMENTS_AUTHORITY = "com.android.providers.media.documents"
    }
}
