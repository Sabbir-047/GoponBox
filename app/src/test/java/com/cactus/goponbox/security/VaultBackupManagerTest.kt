package com.cactus.goponbox.security

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.repository.VaultRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultBackupManagerTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private lateinit var context: Context
    private lateinit var sourceDb: VaultDatabase
    private lateinit var sourceRepo: VaultRepository
    private lateinit var sourceBackupManager: VaultBackupManager
    private lateinit var vaultBlobsDir: File
    private lateinit var tempDecryptedDir: File
    private lateinit var viewerEphemeralDir: File
    private lateinit var stagingDir: File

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
        stagingDir = File(context.cacheDir, "backup_test_sources")

        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()
        viewerEphemeralDir.deleteRecursively()
        stagingDir.deleteRecursively()
        stagingDir.mkdirs()

        sourceDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val deviceAKey = generateTestKey()
        sourceRepo = VaultRepository(
            context = context,
            vaultDao = sourceDb.vaultDao(),
            cryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { deviceAKey })),
            ioDispatcher = testDispatcher
        )
        sourceBackupManager = VaultBackupManager(sourceRepo, ioDispatcher = testDispatcher)
    }

    @After
    fun tearDown() {
        sourceDb.close()
        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()
        viewerEphemeralDir.deleteRecursively()
        stagingDir.deleteRecursively()
    }

    @Test
    fun exportAndImportIntoFreshVaultPreservesExactBytesMetadataAndSkipsDuplicates() = runTest(testDispatcher) {
        val docBytes = "%PDF-1.4\nTax Deed Payload — গপোনবক্স".toByteArray(Charsets.UTF_8)
        val noteBytes = "Recovery passphrase checklist\nItem 1\nItem 2".toByteArray(Charsets.UTF_8)

        val file1 = File(stagingDir, "National_ID_Scan.pdf").apply { writeBytes(docBytes) }
        val file2 = File(stagingDir, "Recovery_Notes.txt").apply { writeBytes(noteBytes) }

        val orig1 = sourceRepo.importFromUri(Uri.fromFile(file1), displayNameOverride = "National_ID_Scan.pdf").getOrThrow()
        val orig2 = sourceRepo.importFromUri(Uri.fromFile(file2), displayNameOverride = "Recovery_Notes.txt").getOrThrow()

        val backupOut = ByteArrayOutputStream()
        val passphrase = "BackupPassphrase!2026".toCharArray()
        val exportResult = sourceBackupManager.exportBackup(passphrase, backupOut)
        assertEquals(2, exportResult.exportedCount)

        val gboxBytes = backupOut.toByteArray()
        assertTrue(gboxBytes.size > VaultBackupManager.HEADER_SIZE_BYTES + VaultBackupManager.GCM_TAG_LENGTH_BYTES)
        assertArrayEquals(VaultBackupManager.MAGIC_BYTES, gboxBytes.copyOfRange(0, 4))
        assertEquals(VaultBackupManager.FORMAT_VERSION, gboxBytes[4])

        // Ensure zero plaintext or cache temp files were created during export.
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

        // Wipe vault storage and create a fresh database with a brand new Keystore key (simulating new device).
        sourceDb.close()
        vaultBlobsDir.deleteRecursively()

        val targetDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val deviceBKey = generateTestKey()
            val targetRepo = VaultRepository(
                context = context,
                vaultDao = targetDb.vaultDao(),
                cryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { deviceBKey })),
                ioDispatcher = testDispatcher
            )
            val targetBackupManager = VaultBackupManager(targetRepo, ioDispatcher = testDispatcher)

            val importResult = targetBackupManager.importBackup(
                "BackupPassphrase!2026".toCharArray(),
                ByteArrayInputStream(gboxBytes)
            )
            assertEquals(2, importResult.importedCount)
            assertEquals(0, importResult.skippedCount)
            assertEquals(2, importResult.totalInBackup)

            val restoredFiles = targetRepo.getVaultFilesSnapshot()
            assertEquals(2, restoredFiles.size)

            val restored1 = restoredFiles.first { it.originalName == "National_ID_Scan.pdf" }
            val restored2 = restoredFiles.first { it.originalName == "Recovery_Notes.txt" }
            assertEquals(orig1.fileSizeBytes, restored1.fileSizeBytes)
            assertEquals(orig1.createdAt, restored1.createdAt)
            assertEquals(orig2.fileSizeBytes, restored2.fileSizeBytes)
            assertEquals(orig2.createdAt, restored2.createdAt)

            assertArrayEquals(docBytes, targetRepo.decryptDocumentBytes(restored1.id))
            assertArrayEquals(noteBytes, targetRepo.decryptDocumentBytes(restored2.id))
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
            assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

            // Re-importing same backup skips identical duplicates safely.
            val secondImport = targetBackupManager.importBackup(
                "BackupPassphrase!2026".toCharArray(),
                ByteArrayInputStream(gboxBytes)
            )
            assertEquals(0, secondImport.importedCount)
            assertEquals(2, secondImport.skippedCount)
            assertEquals(2, targetRepo.getVaultFilesSnapshot().size)
        } finally {
            targetDb.close()
        }
    }

    @Test
    fun wrongPassphraseRejectedWithoutModifyingExistingVault() = runTest(testDispatcher) {
        val secretFile = File(stagingDir, "Existing.txt").apply {
            writeBytes("Already inside vault".toByteArray(Charsets.UTF_8))
        }
        val existing = sourceRepo.importFromUri(Uri.fromFile(secretFile), "Existing.txt").getOrThrow()

        val out = ByteArrayOutputStream()
        sourceBackupManager.exportBackup("CorrectPassword99".toCharArray(), out)
        val gboxBytes = out.toByteArray()

        var thrown: Throwable? = null
        try {
            sourceBackupManager.importBackup(
                "WrongPassword11".toCharArray(),
                ByteArrayInputStream(gboxBytes)
            )
        } catch (t: Throwable) {
            thrown = t
        }
        assertTrue(
            "Expected InvalidBackupPassphraseException, got $thrown",
            thrown is InvalidBackupPassphraseException
        )

        val remaining = sourceRepo.getVaultFilesSnapshot()
        assertEquals(listOf(existing.id), remaining.map { it.id })
        assertArrayEquals("Already inside vault".toByteArray(Charsets.UTF_8), sourceRepo.decryptDocumentBytes(existing.id))
    }

    @Test
    fun corruptedHeaderVersionAndTamperedCiphertextFailSafely() = runTest(testDispatcher) {
        val docFile = File(stagingDir, "Doc.txt").apply { writeBytes("Immutable".toByteArray()) }
        sourceRepo.importFromUri(Uri.fromFile(docFile), "Doc.txt").getOrThrow()

        val out = ByteArrayOutputStream()
        sourceBackupManager.exportBackup("TamperTest#2026".toCharArray(), out)
        val validGbox = out.toByteArray()

        // 1. Corrupt magic header
        val badMagic = validGbox.copyOf().apply { this[0] = 'X'.code.toByte() }
        assertThrows(CorruptedBackupException::class.java) {
            kotlinx.coroutines.runBlocking {
                sourceBackupManager.importBackup("TamperTest#2026".toCharArray(), ByteArrayInputStream(badMagic))
            }
        }

        // 2. Unsupported format version
        val badVersion = validGbox.copyOf().apply { this[4] = 0x7F }
        assertThrows(CorruptedBackupException::class.java) {
            kotlinx.coroutines.runBlocking {
                sourceBackupManager.importBackup("TamperTest#2026".toCharArray(), ByteArrayInputStream(badVersion))
            }
        }

        // 3. Truncated stream
        val truncated = validGbox.copyOf(20)
        assertThrows(CorruptedBackupException::class.java) {
            kotlinx.coroutines.runBlocking {
                sourceBackupManager.importBackup("TamperTest#2026".toCharArray(), ByteArrayInputStream(truncated))
            }
        }

        // 4. Tampered GCM ciphertext byte
        val tampered = validGbox.copyOf().apply {
            val idx = VaultBackupManager.HEADER_SIZE_BYTES + 4
            this[idx] = (this[idx].toInt() xor 0xFF).toByte()
        }
        var tamperedError: Throwable? = null
        try {
            sourceBackupManager.importBackup("TamperTest#2026".toCharArray(), ByteArrayInputStream(tampered))
        } catch (t: Throwable) {
            tamperedError = t
        }
        assertTrue(tamperedError is InvalidBackupPassphraseException)
        assertEquals(1, sourceRepo.getVaultFilesSnapshot().size)
    }

    @Test
    fun backupRoundTripPreservesFolderNameAndIsNoteAndHandlesLegacyManifest() = runTest(testDispatcher) {
        val createdNote = sourceRepo.createEncryptedNote(
            title = "Emergency Recovery Note",
            content = "alpha-beta-gamma-secret",
            folderName = "Recovery"
        ).getOrThrow()

        val pdfBytes = "%PDF-1.4\nFoldered Scan".toByteArray(Charsets.UTF_8)
        val pdfFile = File(stagingDir, "Deed_Scan.pdf").apply { writeBytes(pdfBytes) }
        val importedDoc = sourceRepo.importFromUri(Uri.fromFile(pdfFile), "Deed_Scan.pdf").getOrThrow()
        sourceRepo.updateItemFolder(importedDoc.id, "Property").getOrThrow()

        val backupOut = ByteArrayOutputStream()
        val exportResult = sourceBackupManager.exportBackup("FolderNotePass2026".toCharArray(), backupOut)
        assertEquals(2, exportResult.exportedCount)
        val gboxBytes = backupOut.toByteArray()

        // Restore into a brand new vault DB + new Keystore key.
        sourceDb.close()
        vaultBlobsDir.deleteRecursively()
        val freshDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val freshKey = generateTestKey()
            val freshRepo = VaultRepository(
                context = context,
                vaultDao = freshDb.vaultDao(),
                cryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { freshKey })),
                ioDispatcher = testDispatcher
            )
            val freshBackupManager = VaultBackupManager(freshRepo, ioDispatcher = testDispatcher)

            val importResult = freshBackupManager.importBackup(
                "FolderNotePass2026".toCharArray(),
                ByteArrayInputStream(gboxBytes)
            )
            assertEquals(2, importResult.importedCount)
            assertEquals(0, importResult.skippedCount)

            val restoredItems = freshRepo.getVaultFilesSnapshot()
            val restoredNote = restoredItems.first { it.originalName == createdNote.originalName }
            val restoredDoc = restoredItems.first { it.originalName == "Deed_Scan.pdf" }

            assertTrue(restoredNote.isNote)
            assertEquals("Recovery", restoredNote.folderName)
            assertEquals("text/plain", restoredNote.mimeType)
            assertEquals(
                "alpha-beta-gamma-secret",
                String(freshRepo.decryptDocumentBytes(restoredNote.id), Charsets.UTF_8)
            )

            assertFalse(restoredDoc.isNote)
            assertEquals("Property", restoredDoc.folderName)
            assertArrayEquals(pdfBytes, freshRepo.decryptDocumentBytes(restoredDoc.id))

            // Verify legacy v1 manifest without folderName / isNote defaults to null and false cleanly.
            val legacyBytes = buildSyntheticLegacyV1Backup(
                passphrase = "LegacyPass2026".toCharArray(),
                entryName = "items/0_legacy",
                originalName = "LegacyFile.txt",
                mimeType = "text/plain",
                payload = "Legacy payload".toByteArray(Charsets.UTF_8),
                addedAt = 1_700_123_456L
            )
            val legacyResult = freshBackupManager.importBackup(
                "LegacyPass2026".toCharArray(),
                ByteArrayInputStream(legacyBytes)
            )
            assertEquals(1, legacyResult.importedCount)
            val legacyEntity = freshRepo.getVaultFilesSnapshot().first { it.originalName == "LegacyFile.txt" }
            assertNull(legacyEntity.folderName)
            assertFalse(legacyEntity.isNote)
            assertArrayEquals("Legacy payload".toByteArray(Charsets.UTF_8), freshRepo.decryptDocumentBytes(legacyEntity.id))
        } finally {
            freshDb.close()
        }
    }

    private fun buildSyntheticLegacyV1Backup(
        passphrase: CharArray,
        entryName: String,
        originalName: String,
        mimeType: String,
        payload: ByteArray,
        addedAt: Long
    ): ByteArray {
        val zipBuffer = ByteArrayOutputStream()
        ZipOutputStream(zipBuffer).use { zipOut ->
            zipOut.putNextEntry(ZipEntry(entryName))
            zipOut.write(payload)
            zipOut.closeEntry()

            val legacyManifest = JSONObject().apply {
                put("version", 1)
                put("exportedAt", addedAt)
                put(
                    "items",
                    JSONArray().put(
                        JSONObject().apply {
                            put("entryName", entryName)
                            put("originalName", originalName)
                            put("mimeType", mimeType)
                            put("sizeBytes", payload.size.toLong())
                            put("addedAt", addedAt)
                        }
                    )
                )
            }.toString().toByteArray(Charsets.UTF_8)
            zipOut.putNextEntry(ZipEntry(VaultBackupManager.MANIFEST_ENTRY_NAME))
            zipOut.write(legacyManifest)
            zipOut.closeEntry()
        }

        val salt = ByteArray(VaultBackupManager.SALT_LENGTH_BYTES) { 0x1A }
        val iv = ByteArray(VaultBackupManager.IV_LENGTH_BYTES) { 0x2B }
        val keySpec = PBEKeySpec(passphrase, salt, VaultBackupManager.PBKDF2_ITERATIONS, VaultBackupManager.AES_KEY_SIZE_BITS)
        val keyBytes = SecretKeyFactory.getInstance(VaultBackupManager.PBKDF2_ALGORITHM).generateSecret(keySpec).encoded
        val cipher = Cipher.getInstance(VaultBackupManager.CIPHER_TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(VaultBackupManager.GCM_TAG_LENGTH_BITS, iv))
        }
        val ciphertext = cipher.doFinal(zipBuffer.toByteArray())
        return ByteArrayOutputStream().apply {
            write(VaultBackupManager.MAGIC_BYTES)
            write(VaultBackupManager.FORMAT_VERSION.toInt())
            write(salt)
            write(iv)
            write(ciphertext)
        }.toByteArray()
    }

    @Test
    fun backupExportAndImportStrictlyIsolateDecoyVaultFromPrimaryVault() = runTest(testDispatcher) {
        val realNote = sourceRepo.createEncryptedNote(
            title = "Real_Vault_Secret",
            content = "real-secret-content",
            folderName = "RealFolder",
            isDecoy = false
        ).getOrThrow()
        val decoyNote = sourceRepo.createEncryptedNote(
            title = "Decoy_Grocery_List",
            content = "Milk, Eggs, Bread",
            folderName = "Errands",
            isDecoy = true
        ).getOrThrow()

        // Exporting in decoy mode must contain ONLY decoy items and never leak real vault files.
        val decoyBackupOut = ByteArrayOutputStream()
        val decoyExport = sourceBackupManager.exportBackup(
            passphrase = "DecoyBackupPass2026".toCharArray(),
            outputStream = decoyBackupOut,
            isDecoy = true
        )
        assertEquals(1, decoyExport.exportedCount)

        // Exporting in normal mode must contain ONLY primary vault items and never decoy items.
        val primaryBackupOut = ByteArrayOutputStream()
        val primaryExport = sourceBackupManager.exportBackup(
            passphrase = "PrimaryBackupPass2026".toCharArray(),
            outputStream = primaryBackupOut,
            isDecoy = false
        )
        assertEquals(1, primaryExport.exportedCount)

        val freshDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val freshKey = generateTestKey()
            val freshRepo = VaultRepository(
                context = context,
                vaultDao = freshDb.vaultDao(),
                cryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { freshKey })),
                ioDispatcher = testDispatcher
            )
            val freshBackupManager = VaultBackupManager(freshRepo, ioDispatcher = testDispatcher)

            val importDecoyResult = freshBackupManager.importBackup(
                passphrase = "DecoyBackupPass2026".toCharArray(),
                inputStream = ByteArrayInputStream(decoyBackupOut.toByteArray()),
                isDecoy = true
            )
            assertEquals(1, importDecoyResult.importedCount)
            assertEquals(listOf(decoyNote.originalName), freshRepo.getVaultFilesSnapshot(isDecoy = true).map { it.originalName })
            assertTrue(freshRepo.getVaultFilesSnapshot(isDecoy = false).isEmpty())

            val importPrimaryResult = freshBackupManager.importBackup(
                passphrase = "PrimaryBackupPass2026".toCharArray(),
                inputStream = ByteArrayInputStream(primaryBackupOut.toByteArray()),
                isDecoy = false
            )
            assertEquals(1, importPrimaryResult.importedCount)
            assertEquals(listOf(realNote.originalName), freshRepo.getVaultFilesSnapshot(isDecoy = false).map { it.originalName })
            assertEquals(listOf(decoyNote.originalName), freshRepo.getVaultFilesSnapshot(isDecoy = true).map { it.originalName })
        } finally {
            freshDb.close()
        }
    }
}
