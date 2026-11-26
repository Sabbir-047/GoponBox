package com.cactus.goponbox.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.cactus.goponbox.data.db.VaultDao
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.security.CryptoEngine
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Coordinates zero-permission Storage Access Framework (SAF) ingestion, AES-256-GCM
 * stream encryption into app-private storage, ephemeral cache decryption via `FileProvider`,
 * and Room metadata persistence.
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
    private val vaultBlobsDir: File = File(appContext.filesDir, VAULT_BLOBS_DIR)
    private val tempDecryptedDir: File = File(appContext.cacheDir, DECRYPTED_TEMP_DIR)

    /**
     * Observes all encrypted vault items ordered newest-first.
     */
    fun observeVaultFiles(): Flow<List<VaultFileEntity>> = vaultDao.getAllFiles()

    /**
     * Streams a user-selected document from [uri] via `ContentResolver`, encrypts it into
     * `filesDir/vault_blobs/<uuid>.dat`, and records its metadata in Room.
     *
     * Cleans up any partially written `.dat` file if streaming or persistence fails.
     */
    suspend fun importFromUri(
        uri: Uri,
        displayNameOverride: String? = null
    ): Result<VaultFileEntity> = withContext(ioDispatcher) {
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

            val entity = VaultFileEntity(
                id = id,
                originalName = resolvedName,
                mimeType = mimeType,
                encryptedFileName = encryptedFileName,
                fileSizeBytes = countingInput.bytesRead,
                createdAt = System.currentTimeMillis()
            )
            vaultDao.insertFile(entity)
            Result.success(entity)
        } catch (t: Throwable) {
            blobFile?.let { runCatching { if (it.exists()) it.delete() } }
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Decrypts the vault item matching [fileId] into `cacheDir/decrypted_temp/<sanitized_name>`
     * and returns a scoped `FileProvider` URI for ephemeral viewing.
     */
    suspend fun prepareTempDecryptedUri(fileId: String): Result<Uri> = withContext(ioDispatcher) {
        var tempFile: File? = null
        try {
            val entity = vaultDao.getFileById(fileId)
                ?: throw NoSuchElementException("Vault entry not found for id: $fileId")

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
     * Deletes the encrypted `.dat` blob, any matching decrypted cache preview, and the Room row
     * for [fileId].
     */
    suspend fun deleteVaultFile(fileId: String): Result<Unit> = withContext(ioDispatcher) {
        try {
            val entity = vaultDao.getFileById(fileId)
            if (entity != null) {
                val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
                if (blobFile.exists()) {
                    blobFile.delete()
                }
                val itemTempDir = File(tempDecryptedDir, entity.id)
                if (itemTempDir.exists()) {
                    itemTempDir.deleteRecursively()
                }
            } else {
                val fallbackBlob = File(vaultBlobsDir, "$fileId.dat")
                if (fallbackBlob.exists()) {
                    fallbackBlob.delete()
                }
                val fallbackTempDir = File(tempDecryptedDir, fileId)
                if (fallbackTempDir.exists()) {
                    fallbackTempDir.deleteRecursively()
                }
            }

            vaultDao.deleteFileById(fileId)
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
    }

    /**
     * Securely removes all ephemeral decrypted files inside `cacheDir/decrypted_temp` without
     * affecting encrypted blobs in `filesDir/vault_blobs`.
     */
    suspend fun clearTempDecryptedFiles(): Result<Unit> = withContext(ioDispatcher) {
        try {
            if (tempDecryptedDir.exists()) {
                tempDecryptedDir.listFiles()?.forEach { child ->
                    child.deleteRecursively()
                }
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(t)
        }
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
        private const val DEFAULT_MIME_TYPE = "application/octet-stream"
    }
}

