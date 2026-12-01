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
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
