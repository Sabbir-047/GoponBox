package com.cactus.goponbox.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.data.db.VaultDao
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.security.CryptoEngine
import com.cactus.goponbox.security.KeystoreManager
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: VaultDatabase
    private lateinit var vaultDao: VaultDao
    private lateinit var repository: VaultRepository
    private lateinit var vaultBlobsDir: File
    private lateinit var tempDecryptedDir: File
    private lateinit var sourceStagingDir: File

    private fun generateTestKey(): SecretKey {
        val generator = KeyGenerator.getInstance("AES")
        generator.init(256)
        return generator.generateKey()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vaultBlobsDir = File(context.filesDir, VaultRepository.VAULT_BLOBS_DIR)
        tempDecryptedDir = File(context.cacheDir, VaultRepository.DECRYPTED_TEMP_DIR)
        sourceStagingDir = File(context.cacheDir, "test_sources")

        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()
        sourceStagingDir.deleteRecursively()
        sourceStagingDir.mkdirs()

        database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vaultDao = database.vaultDao()

        val testKey = generateTestKey()
        val testCryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { testKey }))
        repository = VaultRepository(
            context = context,
            vaultDao = vaultDao,
            cryptoEngine = testCryptoEngine,
            ioDispatcher = UnconfinedTestDispatcher(),
            fileUriResolver = { file ->
                assertEquals(tempDecryptedDir.canonicalPath, file.parentFile?.parentFile?.canonicalPath)
                Uri.fromFile(file)
            }
        )
    }

    @After
    fun tearDown() {
        database.close()
        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()
        sourceStagingDir.deleteRecursively()
    }

    private fun createSourceUri(fileName: String, content: ByteArray): Uri {
        val sourceFile = File(sourceStagingDir, fileName)
        sourceFile.writeBytes(content)
        return Uri.fromFile(sourceFile)
    }

    @Test
    fun importAndDecryptRoundTripPreservesMetadataAndContent() = runTest {
        val originalBytes = "গোপনবক্স secret document content — round-trip check".toByteArray(Charsets.UTF_8)
        val sourceUri = createSourceUri("tax_return_2026.pdf", originalBytes)

        val importResult = repository.importFromUri(sourceUri, displayNameOverride = "tax_return_2026.pdf")
        assertTrue(importResult.isSuccess)
        val entity = importResult.getOrThrow()

        assertEquals("tax_return_2026.pdf", entity.originalName)
        assertEquals(originalBytes.size.toLong(), entity.fileSizeBytes)

        val storedBlob = File(vaultBlobsDir, entity.encryptedFileName)
        assertTrue("Encrypted .dat blob must exist in vault_blobs", storedBlob.exists())
        assertFalse("Stored blob must not contain plaintext", storedBlob.readBytes().contentEquals(originalBytes))

        val persisted = vaultDao.getFileById(entity.id)
        assertEquals(entity, persisted)

        val decryptResult = repository.prepareTempDecryptedUri(entity.id)
        assertTrue(
            "prepareTempDecryptedUri failed: ${decryptResult.exceptionOrNull()?.stackTraceToString()}",
            decryptResult.isSuccess
        )
        val contentUri = decryptResult.getOrThrow()

        // Verify FileProvider is registered in AndroidManifest.xml with expected authority
        val providerInfo = context.packageManager.resolveContentProvider(
            "${context.packageName}.fileprovider",
            PackageManager.GET_META_DATA
        )
        assertEquals(FileProvider::class.java.name, providerInfo?.name)

        val decryptedFile = File(File(tempDecryptedDir, entity.id), "tax_return_2026.pdf")
        assertTrue("Decrypted file must exist in cache/decrypted_temp/<id>/", decryptedFile.exists())
        assertArrayEquals(originalBytes, decryptedFile.readBytes())

        val streamBytes = context.contentResolver.openInputStream(contentUri)?.use { it.readBytes() }
        assertArrayEquals(originalBytes, streamBytes)
    }

    @Test
    fun importMissingOrUnreadableUriFailsCleanlyWithoutOrphanedRow() = runTest {
        val missingFile = File(sourceStagingDir, "does_not_exist.pdf")
        val missingUri = Uri.fromFile(missingFile)

        val result = repository.importFromUri(missingUri)

        assertTrue(result.isFailure)
        assertEquals(0, repository.observeVaultFiles().first().size)
        val blobFiles = vaultBlobsDir.listFiles()?.toList().orEmpty()
        assertTrue("No partial .dat blobs should remain after failed import", blobFiles.isEmpty())
    }

    @Test
    fun deleteVaultFileRemovesDbRowEncryptedBlobAndTempFile() = runTest {
        val payload = "Delete target payload".toByteArray(Charsets.UTF_8)
        val entity = repository.importFromUri(createSourceUri("delete_me.txt", payload)).getOrThrow()

        // Also materialize a temp decrypted file so delete must clean all three locations
        assertTrue(repository.prepareTempDecryptedUri(entity.id).isSuccess)

        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        val tempFile = File(File(tempDecryptedDir, entity.id), entity.originalName)
        assertTrue(blobFile.exists())
        assertTrue(tempFile.exists())

        val deleteResult = repository.deleteVaultFile(entity.id)
        assertTrue(deleteResult.isSuccess)

        assertNull(vaultDao.getFileById(entity.id))
        assertFalse("Encrypted .dat blob must be deleted", blobFile.exists())
        assertFalse("Temp decrypted file must be deleted", tempFile.exists())
    }

    @Test
    fun clearTempDecryptedFilesWipesCacheWithoutTouchingVaultBlobs() = runTest {
        val payload = "Persistent encrypted payload".toByteArray(Charsets.UTF_8)
        val entity = repository.importFromUri(createSourceUri("keep_encrypted.bin", payload)).getOrThrow()
        assertTrue(repository.prepareTempDecryptedUri(entity.id).isSuccess)

        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        val tempFile = File(File(tempDecryptedDir, entity.id), entity.originalName)
        assertTrue(blobFile.exists())
        assertTrue(tempFile.exists())

        val clearResult = repository.clearTempDecryptedFiles()
        assertTrue(clearResult.isSuccess)

        assertTrue("Temp cache directory should have zero files", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue("Encrypted .dat blob in vault_blobs must remain intact", blobFile.exists())
        assertEquals(1, repository.observeVaultFiles().first().size)
    }

    @Test
    fun prepareTempDecryptedUriForMissingIdReturnsFailure() = runTest {
        val result = repository.prepareTempDecryptedUri("non-existent-file-id")

        assertTrue(result.isFailure)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
    }

    @Test
    fun tamperedVaultBlobFailsDecryptionCleanly() = runTest {
        val payload = "Tamper-sensitive medical record".toByteArray(Charsets.UTF_8)
        val entity = repository.importFromUri(createSourceUri("medical.txt", payload)).getOrThrow()

        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        val corruptedBytes = blobFile.readBytes()
        val tamperIndex = CryptoEngine.HEADER_SIZE_BYTES + 2
        corruptedBytes[tamperIndex] = (corruptedBytes[tamperIndex].toInt() xor 0x3C).toByte()
        blobFile.writeBytes(corruptedBytes)

        val decryptResult = repository.prepareTempDecryptedUri(entity.id)

        assertTrue("Tampered blob decryption must return Result.failure", decryptResult.isFailure)
        val tempFile = File(File(tempDecryptedDir, entity.id), entity.originalName)
        assertFalse("No partial decrypted file should remain after failed authentication", tempFile.exists())
    }
}

