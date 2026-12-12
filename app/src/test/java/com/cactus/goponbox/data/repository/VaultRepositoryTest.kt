package com.cactus.goponbox.data.repository

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.data.db.VaultDao
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.security.CryptoEngine
import com.cactus.goponbox.security.KeystoreManager
import com.cactus.goponbox.security.VaultBackupManager
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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
    private lateinit var viewerEphemeralDir: File
    private lateinit var sourceStagingDir: File
    private lateinit var testCryptoEngine: CryptoEngine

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
        viewerEphemeralDir = File(context.cacheDir, VaultRepository.VIEWER_EPHEMERAL_DIR)
        sourceStagingDir = File(context.cacheDir, "test_sources")

        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()
        viewerEphemeralDir.deleteRecursively()
        sourceStagingDir.deleteRecursively()
        sourceStagingDir.mkdirs()
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vaultDao = database.vaultDao()

        val testKey = generateTestKey()
        testCryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { testKey }))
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
        viewerEphemeralDir.deleteRecursively()
        sourceStagingDir.deleteRecursively()
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        DeletableTestProvider.clearEntries()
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
    fun deleteVaultFileSoftDeletesToTrashPreservingBlobUntilPermanentDelete() = runTest {
        val payload = "Delete target payload".toByteArray(Charsets.UTF_8)
        val entity = repository.importFromUri(createSourceUri("delete_me.txt", payload)).getOrThrow()

        // Also materialize a temp decrypted file so soft-delete cleans plaintext cache while preserving .dat blob.
        assertTrue(repository.prepareTempDecryptedUri(entity.id).isSuccess)

        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        val tempFile = File(File(tempDecryptedDir, entity.id), entity.originalName)
        assertTrue(blobFile.exists())
        assertTrue(tempFile.exists())

        val deleteResult = repository.deleteVaultFile(entity.id)
        assertTrue(deleteResult.isSuccess)

        val trashedRow = vaultDao.getFileById(entity.id)
        assertNotNull(trashedRow)
        assertNotNull(trashedRow?.deletedAt)
        assertTrue(repository.observeVaultFiles().first().isEmpty())
        assertEquals(listOf(entity.id), repository.observeTrashedFiles().first().map { it.id })
        assertTrue("Encrypted .dat blob must remain while item is in Recycle Bin", blobFile.exists())
        assertFalse("Temp decrypted file must be deleted on move to trash", tempFile.exists())

        val permResult = repository.permanentlyDeleteFile(entity.id, isDecoy = false)
        assertTrue(permResult.isSuccess)
        assertNull(vaultDao.getFileById(entity.id))
        assertFalse("Encrypted .dat blob must be deleted on permanent delete", blobFile.exists())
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

    @Test
    fun importDocumentPersistsSourceUriAndDeletesSourceWhenSupported() = runTest {
        Robolectric.setupContentProvider(DeletableTestProvider::class.java, DeletableTestProvider.AUTHORITY)
        val payload = "Move-into-vault payload bytes".toByteArray(Charsets.UTF_8)
        val uri = Uri.parse("content://${DeletableTestProvider.AUTHORITY}/docs/lease.pdf")
        DeletableTestProvider.register(uri, "lease.pdf", "application/pdf", payload.size.toLong(), allowDelete = true)
        Shadows.shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(payload))

        val result = repository.importDocument(uri)
        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()

        assertTrue("Expected sourceDeleted=true when provider supports deletion", outcome.sourceDeleted)
        assertNull(outcome.pendingMediaDeleteUri)
        assertEquals(uri.toString(), outcome.document.sourceUri)
        assertTrue(DeletableTestProvider.deletedUris.contains(uri.toString()))
        assertTrue(File(vaultBlobsDir, outcome.document.encryptedFileName).exists())
        assertEquals(outcome.document, vaultDao.getFileById(outcome.document.id))
    }

    @Test
    fun importDocumentRetainsEncryptedEntryWhenSourceDeletionUnsupported() = runTest {
        Robolectric.setupContentProvider(DeletableTestProvider::class.java, DeletableTestProvider.AUTHORITY)
        val payload = "Read-only media provider payload".toByteArray(Charsets.UTF_8)
        val uri = Uri.parse("content://${DeletableTestProvider.AUTHORITY}/docs/readonly_photo.jpg")
        DeletableTestProvider.register(
            uri,
            "readonly_photo.jpg",
            "image/jpeg",
            payload.size.toLong(),
            allowDelete = false
        )
        Shadows.shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(payload))

        val result = repository.importDocument(uri)
        assertTrue(result.isSuccess)
        val outcome = result.getOrThrow()

        assertFalse("Expected sourceDeleted=false when provider blocks deletion", outcome.sourceDeleted)
        assertEquals(uri, outcome.pendingMediaDeleteUri)
        assertEquals(uri.toString(), outcome.document.sourceUri)
        assertFalse(DeletableTestProvider.deletedUris.contains(uri.toString()))
        assertTrue(File(vaultBlobsDir, outcome.document.encryptedFileName).exists())
        assertEquals(outcome.document, vaultDao.getFileById(outcome.document.id))
    }

    @Test
    fun exportDecryptedToUriWritesExactBytesAndRemovesFromVault() = runTest {
        val originalBytes = "Restore back to shared storage payload — গপোনবক্স".toByteArray(Charsets.UTF_8)
        val sourceUri = createSourceUri("contract_restore.pdf", originalBytes)
        val entity = repository.importFromUri(sourceUri).getOrThrow()

        // Also create a temp decrypted cache file to confirm restore cleans it up too
        assertTrue(repository.prepareTempDecryptedUri(entity.id).isSuccess)
        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)
        assertTrue(blobFile.exists())

        val destinationFile = File(sourceStagingDir, "restored_contract.pdf")
        val destinationUri = Uri.fromFile(destinationFile)

        val exportResult = repository.exportDecryptedToUri(entity.id, destinationUri)
        assertTrue(
            "exportDecryptedToUri failed: ${exportResult.exceptionOrNull()?.stackTraceToString()}",
            exportResult.isSuccess
        )
        assertEquals(entity, exportResult.getOrThrow())
        assertArrayEquals(originalBytes, destinationFile.readBytes())
        assertFalse("Encrypted .dat blob must be removed after successful restore", blobFile.exists())
        assertNull("Room entry must be removed after successful restore", vaultDao.getFileById(entity.id))
        assertTrue("No temp cache files may remain after restore", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
    }

    @Test
    fun exportDecryptedToUriFailurePreservesVaultEntryAndBlob() = runTest {
        val payload = "Keep safe when destination fails".toByteArray(Charsets.UTF_8)
        val entity = repository.importFromUri(createSourceUri("safe.txt", payload)).getOrThrow()
        val blobFile = File(vaultBlobsDir, entity.encryptedFileName)

        // Register an OutputStream that fails on write to simulate provider I/O failure
        val badDestinationUri = Uri.parse("content://com.cactus.goponbox.nonexistent/cannot_write")
        val failingStream = object : OutputStream() {
            override fun write(b: Int) {
                throw IOException("Simulated destination write failure")
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                throw IOException("Simulated destination write failure")
            }
        }
        Shadows.shadowOf(context.contentResolver).registerOutputStream(badDestinationUri, failingStream)
        val exportResult = repository.exportDecryptedToUri(entity.id, badDestinationUri)

        assertTrue("Export to unreadable/invalid provider URI must fail", exportResult.isFailure)
        assertTrue("Encrypted .dat blob must remain intact on failed restore", blobFile.exists())
        assertNotNull("Room entry must remain intact on failed restore", vaultDao.getFileById(entity.id))
    }

    @Test
    fun resolveMediaStoreUriExtractsMediaProviderUriFromMediaDocuments() {
        val imageDocUri = Uri.parse("content://com.android.providers.media.documents/document/image%3A42")
        val resolved = repository.resolveMediaStoreUri(imageDocUri)

        assertNotNull(resolved)
        assertEquals(
            Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "42"),
            resolved
        )

        val nonMediaUri = Uri.parse("content://com.example.other/file/99")
        assertNull(repository.resolveMediaStoreUri(nonMediaUri))
    }

    @Test
    fun decryptDocumentBytesReturnsExactBytesWithoutTouchingTempDirs() = runTest {
        val imagePayload = ByteArray(1024) { index -> (index * 17 and 0xFF).toByte() }
        val entity = repository.importFromUri(
            uri = createSourceUri("in_memory_photo.png", imagePayload),
            displayNameOverride = "in_memory_photo.png"
        ).getOrThrow()

        val decrypted = repository.decryptDocumentBytes(entity.id)
        assertArrayEquals(imagePayload, decrypted)
        assertTrue(
            "In-memory decryption must not write into decrypted_temp",
            tempDecryptedDir.listFiles()?.isEmpty() ?: true
        )
        assertTrue(
            "In-memory decryption must not write into viewer_ephemeral",
            viewerEphemeralDir.listFiles()?.isEmpty() ?: true
        )
    }

    @Test
    fun openEphemeralPdfUsesViewerEphemeralDirAndDeletesFileOnCloseAndClear() = runTest {
        val pdfBytes = "%PDF-1.4\n%Sample PDF stream\n".toByteArray(Charsets.UTF_8)
        val entity = repository.importFromUri(
            uri = createSourceUri("deed_scan.pdf", pdfBytes),
            displayNameOverride = "deed_scan.pdf"
        ).getOrThrow()

        val session = repository.openEphemeralPdf(entity.id)
        assertTrue(session.file.exists())
        assertTrue(
            "Ephemeral PDF must live inside cacheDir/viewer_ephemeral",
            session.file.canonicalPath.startsWith(viewerEphemeralDir.canonicalPath + File.separator)
        )
        assertTrue(
            "Ephemeral PDF must not live inside FileProvider's decrypted_temp",
            tempDecryptedDir.listFiles()?.isEmpty() ?: true
        )

        // FileProvider must refuse to share files outside decrypted_temp.
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", session.file)
        }

        val descriptorBytes = ParcelFileDescriptor.AutoCloseInputStream(session.descriptor).use { it.readBytes() }
        assertArrayEquals(pdfBytes, descriptorBytes)

        session.close()
        assertFalse("Closing EphemeralPdfSession must immediately delete ephemeral PDF", session.file.exists())

        // Opening another ephemeral PDF and clearing viewer_ephemeral also cleans it while keeping .dat intact.
        val secondSession = repository.openEphemeralPdf(entity.id)
        assertTrue(secondSession.file.exists())
        assertTrue(repository.clearViewerEphemeralFiles().isSuccess)
        assertFalse(secondSession.file.exists())
        secondSession.close()
        assertTrue(File(vaultBlobsDir, entity.encryptedFileName).exists())
    }

    @Test
    fun createUpdateEncryptedNoteAndAssignFoldersZeroLeak() = runTest {
        val initialBody = "Seed phrase line 1\nগোপন নোট line 2"
        val createResult = repository.createEncryptedNote(
            title = "Recovery Codes",
            content = initialBody,
            folderName = "  Identity  "
        )
        assertTrue(createResult.isSuccess)
        val created = createResult.getOrThrow()

        assertTrue(created.isNote)
        assertEquals("Recovery Codes", created.originalName)
        assertEquals("text/plain", created.mimeType)
        assertEquals("Identity", created.folderName)
        assertEquals(initialBody.toByteArray(Charsets.UTF_8).size.toLong(), created.fileSizeBytes)

        val blobFile = File(vaultBlobsDir, created.encryptedFileName)
        assertTrue(blobFile.exists())
        assertFalse(String(blobFile.readBytes(), Charsets.UTF_8).contains("Seed phrase"))
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

        assertEquals(initialBody, String(repository.decryptDocumentBytes(created.id), Charsets.UTF_8))

        // Update title, folder, and body -> re-encrypts cleanly and preserves isNote = true.
        val updatedBody = "Rotated backup code: ALPHA-9942"
        val updateResult = repository.updateEncryptedNote(
            documentId = created.id,
            title = "Recovery Codes v2",
            content = updatedBody,
            folderName = "Security"
        )
        assertTrue(updateResult.isSuccess)
        val updated = updateResult.getOrThrow()
        assertEquals("Recovery Codes v2", updated.originalName)
        assertEquals("Security", updated.folderName)
        assertTrue(updated.isNote)
        assertEquals(updatedBody, String(repository.decryptDocumentBytes(created.id), Charsets.UTF_8))
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)

        // Update folder on imported document and validate reserved token rejection.
        val doc = repository.importFromUri(
            uri = createSourceUri("tax_form.pdf", "PDF-DATA".toByteArray()),
            displayNameOverride = "tax_form.pdf"
        ).getOrThrow()
        assertFalse(doc.isNote)
        assertEquals("Finance", repository.updateItemFolder(doc.id, " Finance ").getOrThrow())
        assertEquals("Finance", vaultDao.getFileById(doc.id)?.folderName)

        assertNull(repository.updateItemFolder(doc.id, "   ").getOrThrow())
        assertNull(vaultDao.getFileById(doc.id)?.folderName)
        assertTrue(repository.updateItemFolder(doc.id, VaultRepository.NOTES_FILTER_TOKEN).isFailure)
    }

    @Test
    fun createFolderPersistsEmptyFolderWithoutModifyingExistingFiles() = runTest {
        val doc = repository.importFromUri(
            uri = createSourceUri("unfiled.pdf", "%PDF-1.4\nKeep Unfiled".toByteArray()),
            displayNameOverride = "unfiled.pdf"
        ).getOrThrow()
        assertNull(doc.folderName)

        val folderResult = repository.createFolder("  TravelDocs  ")
        assertTrue(folderResult.isSuccess)
        assertEquals("TravelDocs", folderResult.getOrThrow())
        assertEquals(listOf("TravelDocs"), repository.observeFolderNames().first())
        assertNull("Creating an empty folder must not alter existing files", vaultDao.getFileById(doc.id)?.folderName)

        assertTrue(repository.createFolder("   ").isFailure)
        assertTrue(repository.createFolder(VaultRepository.NOTES_FILTER_TOKEN).isFailure)
    }

    @Test
    fun recoverOrphanedBlobsReindexesAllFormatsSafelyAndSkipsTrackedAndInvalid() = runTest {
        // Tracked item already in Room DB must never be duplicated by recovery.
        val trackedText = "Already tracked in Room".toByteArray(Charsets.UTF_8)
        repository.importFromUri(createSourceUri("tracked.txt", trackedText), "tracked.txt").getOrThrow()

        // Write valid untracked encrypted blobs directly to vault_blobs.
        vaultBlobsDir.mkdirs()
        fun writeOrphanBlob(fileName: String, payload: ByteArray) {
            File(vaultBlobsDir, fileName).outputStream().use { out ->
                testCryptoEngine.encryptStream(ByteArrayInputStream(payload), out)
            }
        }

        val pdfPayload = "%PDF-1.5\nRecovered PDF".toByteArray(Charsets.UTF_8)
        val jpgPayload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val pngPayload = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val webpPayload = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x20, 0x00, 0x00, 0x00,
            'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(), 0x56
        )
        val mp4Payload = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte()
        )
        val txtPayload = "Recovered UTF-8 secret note — গোপনবক্স".toByteArray(Charsets.UTF_8)
        val binPayload = byteArrayOf(0x00, 0x01, 0xFF.toByte(), 0xFE.toByte(), 0x7F)

        writeOrphanBlob("aa112233-orphan.dat", pdfPayload)
        writeOrphanBlob("bb112233-orphan.dat", jpgPayload)
        writeOrphanBlob("cc112233-orphan.dat", pngPayload)
        writeOrphanBlob("dd112233-orphan.dat", webpPayload)
        writeOrphanBlob("ee112233-orphan.dat", mp4Payload)
        writeOrphanBlob("ff112233-orphan.dat", txtPayload)
        writeOrphanBlob("99112233-orphan.dat", binPayload)

        // Ignored files: .tmp staging file + tampered/wrong-key .dat blob.
        File(vaultBlobsDir, "temp-in-progress.dat.tmp").writeBytes(byteArrayOf(1, 2, 3, 4))
        File(vaultBlobsDir, "corrupted-blob.dat").writeBytes(byteArrayOf(9, 8, 7, 6, 5, 4, 3, 2, 1))

        val recovered = repository.recoverOrphanedBlobs()
        assertEquals(7, recovered)
        assertEquals("Idempotent second run must recover 0 files", 0, repository.recoverOrphanedBlobs())
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)

        val allFiles = repository.getVaultFilesSnapshot()
        assertEquals(8, allFiles.size)

        val byBlob = allFiles.associateBy { it.encryptedFileName }
        assertEquals("Recovered_aa112233.pdf", byBlob.getValue("aa112233-orphan.dat").originalName)
        assertEquals("application/pdf", byBlob.getValue("aa112233-orphan.dat").mimeType)
        assertArrayEquals(pdfPayload, repository.decryptDocumentBytes(byBlob.getValue("aa112233-orphan.dat").id))

        assertEquals("Recovered_bb112233.jpg", byBlob.getValue("bb112233-orphan.dat").originalName)
        assertEquals("image/jpeg", byBlob.getValue("bb112233-orphan.dat").mimeType)

        assertEquals("Recovered_cc112233.png", byBlob.getValue("cc112233-orphan.dat").originalName)
        assertEquals("image/png", byBlob.getValue("cc112233-orphan.dat").mimeType)

        assertEquals("Recovered_dd112233.webp", byBlob.getValue("dd112233-orphan.dat").originalName)
        assertEquals("image/webp", byBlob.getValue("dd112233-orphan.dat").mimeType)

        assertEquals("Recovered_ee112233.mp4", byBlob.getValue("ee112233-orphan.dat").originalName)
        assertEquals("video/mp4", byBlob.getValue("ee112233-orphan.dat").mimeType)

        assertEquals("Recovered_ff112233.txt", byBlob.getValue("ff112233-orphan.dat").originalName)
        assertEquals("text/plain", byBlob.getValue("ff112233-orphan.dat").mimeType)

        assertEquals("Recovered_99112233.bin", byBlob.getValue("99112233-orphan.dat").originalName)
        assertEquals("application/octet-stream", byBlob.getValue("99112233-orphan.dat").mimeType)
        assertNull(byBlob["corrupted-blob.dat"])
    }

    @Test
    fun decoyStorageIsIsolatedFromPrimaryItemsFoldersAndRecovery() = runTest {
        val realDoc = repository.importFromUri(
            uri = createSourceUri("RealSecret.pdf", "%PDF-1.4\nReal".toByteArray()),
            displayNameOverride = "RealSecret.pdf",
            isDecoy = false
        ).getOrThrow()
        repository.createFolder("PrimaryEmpty", isDecoy = false).getOrThrow()
        repository.updateItemFolder(realDoc.id, "RealFolder", isDecoy = false).getOrThrow()

        val decoyNote = repository.createEncryptedNote(
            title = "Decoy Note",
            content = "Just recipes",
            folderName = "Home",
            isDecoy = true
        ).getOrThrow()

        // Primary queries show only real items and real folders.
        val realFiles = repository.observeVaultFiles(isDecoy = false).first()
        assertEquals(listOf(realDoc.id), realFiles.map { it.id })
        assertEquals(listOf("PrimaryEmpty", "RealFolder"), repository.observeFolderNames(isDecoy = false).first())

        // Decoy queries show only decoy items and decoy folders.
        val decoyFiles = repository.observeVaultFiles(isDecoy = true).first()
        assertEquals(listOf(decoyNote.id), decoyFiles.map { it.id })
        assertEquals(listOf("Home"), repository.observeFolderNames(isDecoy = true).first())

        // Cross-mode access attempts fail safely.
        assertTrue(repository.updateItemFolder(realDoc.id, "Hijacked", isDecoy = true).isFailure)
        assertTrue(repository.deleteVaultFile(realDoc.id, isDecoy = true).isFailure)
        assertNotNull(vaultDao.getFileById(realDoc.id))

        // Write an unindexed primary-vault .dat orphan; decoy recovery must skip cleanly (0 recovered),
        // and primary recovery must recover the orphan without duplicating decoy or real rows.
        val orphanBytes = "Orphan primary text".toByteArray(Charsets.UTF_8)
        File(vaultBlobsDir, "orphan01.dat").outputStream().use { out ->
            testCryptoEngine.encryptStream(ByteArrayInputStream(orphanBytes), out)
        }
        assertEquals(0, repository.recoverOrphanedBlobs(isDecoy = true))
        assertEquals(1, repository.recoverOrphanedBlobs(isDecoy = false))
        assertEquals(2, repository.getVaultFilesSnapshot(isDecoy = false).size)
        assertEquals(1, repository.getVaultFilesSnapshot(isDecoy = true).size)
    }

    @Test
    fun screenProtectionPreferenceDefaultsEnabledAndPersistsAcrossInstances() {
        assertTrue(repository.isScreenProtectionEnabled())

        repository.setScreenProtectionEnabled(false)
        assertFalse(repository.isScreenProtectionEnabled())

        val reloadedRepository = VaultRepository(
            context = context,
            vaultDao = vaultDao,
            cryptoEngine = testCryptoEngine,
            ioDispatcher = UnconfinedTestDispatcher(),
            fileUriResolver = { file -> Uri.fromFile(file) }
        )
        assertFalse(reloadedRepository.isScreenProtectionEnabled())

        reloadedRepository.setScreenProtectionEnabled(true)
        assertTrue(repository.isScreenProtectionEnabled())
    }

    @Test
    fun breakInAuditLogRecordsFailuresAttachesPrimaryEncryptedIntruderSnapAndClearsLogs() = runTest {
        assertFalse(repository.isIntruderSnapEnabled())
        repository.setIntruderSnapEnabled(true)
        val reloadedRepo = VaultRepository(
            context = context,
            vaultDao = vaultDao,
            cryptoEngine = testCryptoEngine,
            ioDispatcher = UnconfinedTestDispatcher(),
            fileUriResolver = { file -> Uri.fromFile(file) }
        )
        assertTrue(reloadedRepo.isIntruderSnapEnabled())

        val id1 = repository.recordFailedPinAttempt(
            consecutiveFailures = 1,
            triggeredLockout = false,
            timestampMs = 1_000L
        )
        val id3 = repository.recordFailedPinAttempt(
            consecutiveFailures = 3,
            triggeredLockout = false,
            timestampMs = 3_000L
        )
        val id5 = repository.recordFailedPinAttempt(
            consecutiveFailures = 5,
            triggeredLockout = true,
            timestampMs = 5_000L
        )

        val initialLogs = repository.observeBreakInLogs().first()
        assertEquals(listOf(id5, id3, id1), initialLogs.map { it.id })
        assertTrue(initialLogs[0].triggeredLockout)
        assertFalse(initialLogs[1].triggeredLockout)

        val jpegBytes = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            12, 34, 56, 78,
            0xFF.toByte(), 0xD9.toByte()
        )
        val mutableJpeg = jpegBytes.copyOf()
        val attachResult = repository.attachIntruderPhotoToLog(id3, mutableJpeg)
        assertTrue(attachResult.isSuccess)
        assertTrue("Transient intruder JPEG buffer must be zeroed in finally", mutableJpeg.all { it == 0.toByte() })

        val snapDoc = attachResult.getOrThrow()
        assertTrue(Regex("""^Intruder_Snap_\d{8}_\d{6}\.jpg$""").matches(snapDoc.originalName))
        assertEquals("image/jpeg", snapDoc.mimeType)
        assertEquals(VaultRepository.INTRUDER_SNAPS_FOLDER, snapDoc.folderName)
        assertFalse("Intruder snap must belong strictly to primary vault", snapDoc.isDecoy)
        assertTrue(VaultRepository.INTRUDER_SNAPS_FOLDER in repository.observeFolderNames(isDecoy = false).first())
        assertArrayEquals(jpegBytes, repository.decryptDocumentBytes(snapDoc.id, isDecoy = false))
        assertTrue(repository.getVaultFilesSnapshot(isDecoy = true).isEmpty())
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

        val updatedLogs = repository.observeBreakInLogs().first()
        assertEquals(snapDoc.id, updatedLogs.first { it.id == id3 }.vaultFileId)

        repository.clearBreakInLogs()
        assertTrue(repository.observeBreakInLogs().first().isEmpty())
        // Clearing audit logs preserves the captured encrypted snapshot in the vault.
        assertEquals(listOf(snapDoc.id), repository.getVaultFilesSnapshot(isDecoy = false).map { it.id })
    }

    @Test
    fun recycleBinRetentionRestorePurgeOrphanExclusionDecoyIsolationAndBackupExclusion() = runTest {
        val now = 2_000_000_000_000L
        assertEquals(30, VaultRepository.remainingTrashDays(deletedAt = now, now = now))
        assertEquals(30, VaultRepository.remainingTrashDays(deletedAt = now + 5_000L, now = now))
        assertEquals(1, VaultRepository.remainingTrashDays(deletedAt = now - 29L * VaultRepository.MILLIS_PER_DAY - 1L, now = now))
        assertEquals(0, VaultRepository.remainingTrashDays(deletedAt = now - VaultRepository.TRASH_RETENTION_MILLIS, now = now))
        assertEquals(0, VaultRepository.remainingTrashDays(deletedAt = now - VaultRepository.TRASH_RETENTION_MILLIS - 10_000L, now = now))

        // Import active items and folder, plus decoy item.
        val activeEntity = repository.importFromUri(
            uri = createSourceUri("Active_Tax.pdf", "%PDF-1.4\nActive".toByteArray()),
            displayNameOverride = "Active_Tax.pdf"
        ).getOrThrow()
        val trashedRestoreEntity = repository.importFromUri(
            uri = createSourceUri("Restore_Me.txt", "Restore payload".toByteArray()),
            displayNameOverride = "Restore_Me.txt"
        ).getOrThrow()
        repository.updateItemFolder(trashedRestoreEntity.id, "Medical", isDecoy = false).getOrThrow()

        val decoyEntity = repository.createEncryptedNote(
            title = "DecoyTrash",
            content = "Decoy note",
            isDecoy = true
        ).getOrThrow()

        // Move to trash -> verify folder restoration even if folder row was dropped from vault_folders.
        assertTrue(repository.moveToTrash(trashedRestoreEntity.id, isDecoy = false, deletedAt = now - 1_000L).isSuccess)
        database.openHelper.writableDatabase.execSQL("DELETE FROM vault_folders WHERE name = 'Medical'")
        assertFalse("Medical" in repository.observeFolderNames(isDecoy = false).first())

        // Cross-mode restore/permanent-delete must fail cleanly without touching primary trash.
        assertTrue(repository.restoreFromTrash(trashedRestoreEntity.id, isDecoy = true).isFailure)
        assertTrue(repository.permanentlyDeleteFile(trashedRestoreEntity.id, isDecoy = true).isFailure)

        // Orphan recovery must NOT resurrect blobs sitting in the Recycle Bin.
        assertEquals(0, repository.recoverOrphanedBlobs(isDecoy = false))

        // Backup export excludes trashed entries and only exports Active_Tax.pdf.
        val backupBytesOut = ByteArrayOutputStream()
        val exportResult = VaultBackupManager(repository, UnconfinedTestDispatcher()).exportBackup(
            passphrase = "backup-pass-12".toCharArray(),
            outputStream = backupBytesOut,
            isDecoy = false
        )
        assertEquals(1, exportResult.exportedCount)

        // Restore from trash recovers row & re-creates its FolderEntity cleanly.
        val restored = repository.restoreFromTrash(trashedRestoreEntity.id, isDecoy = false).getOrThrow()
        assertNull(restored.deletedAt)
        assertEquals("Medical", restored.folderName)
        assertTrue("Medical" in repository.observeFolderNames(isDecoy = false).first())
        assertTrue(repository.observeTrashedFiles(isDecoy = false).first().isEmpty())

        // 30-day auto-purge: 29d old item stays, 30d old item is purged cleanly along with .dat blob.
        val day29Id = activeEntity.id
        val day30Id = trashedRestoreEntity.id
        assertTrue(
            repository.moveToTrash(day29Id, isDecoy = false, deletedAt = now - 29L * VaultRepository.MILLIS_PER_DAY).isSuccess
        )
        assertTrue(
            repository.moveToTrash(day30Id, isDecoy = false, deletedAt = now - VaultRepository.TRASH_RETENTION_MILLIS).isSuccess
        )
        assertTrue(repository.moveToTrash(decoyEntity.id, isDecoy = true, deletedAt = now - 5_000L).isSuccess)

        val purged = repository.purgeExpiredTrash(now = now)
        assertEquals(1, purged)
        assertNull(vaultDao.getFileById(day30Id))
        assertFalse(File(vaultBlobsDir, trashedRestoreEntity.encryptedFileName).exists())
        assertNotNull(vaultDao.getFileById(day29Id))
        assertTrue(File(vaultBlobsDir, activeEntity.encryptedFileName).exists())

        // emptyTrash is strictly scoped by isDecoy.
        val emptiedPrimary = repository.emptyTrash(isDecoy = false).getOrThrow()
        assertEquals(1, emptiedPrimary)
        assertFalse(File(vaultBlobsDir, activeEntity.encryptedFileName).exists())
        assertEquals(listOf(decoyEntity.id), repository.observeTrashedFiles(isDecoy = true).first().map { it.id })
        assertTrue(File(vaultBlobsDir, decoyEntity.encryptedFileName).exists())
    }

    class DeletableTestProvider : ContentProvider() {
        private data class Entry(
            val name: String,
            val mimeType: String,
            val size: Long,
            val allowDelete: Boolean
        )

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? {
            val entry = entries[uri.toString()] ?: return null
            val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val cursor = MatrixCursor(cols)
            val row = cols.map { col ->
                when (col) {
                    OpenableColumns.DISPLAY_NAME -> entry.name
                    OpenableColumns.SIZE -> entry.size
                    else -> null
                }
            }
            cursor.addRow(row)
            return cursor
        }

        override fun getType(uri: Uri): String? = entries[uri.toString()]?.mimeType

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val entry = entries[uri.toString()] ?: return 0
            if (!entry.allowDelete) {
                throw SecurityException("Delete denied for read-only entry: $uri")
            }
            deletedUris.add(uri.toString())
            return 1
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0

        companion object {
            const val AUTHORITY = "com.cactus.goponbox.deletabletest"
            private val entries = mutableMapOf<String, Entry>()
            val deletedUris = mutableSetOf<String>()

            fun register(
                uri: Uri,
                name: String,
                mimeType: String,
                size: Long,
                allowDelete: Boolean
            ) {
                entries[uri.toString()] = Entry(name, mimeType, size, allowDelete)
            }

            fun clearEntries() {
                entries.clear()
                deletedUris.clear()
            }
        }
    }
}

