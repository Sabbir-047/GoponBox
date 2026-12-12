package com.cactus.goponbox.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.BiometricAuthManager
import com.cactus.goponbox.security.CryptoEngine
import com.cactus.goponbox.security.KeystoreManager
import com.cactus.goponbox.security.LauncherDisguiseManager
import com.cactus.goponbox.security.PinSecurityManager
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.Executor
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class VaultViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val directExecutor = Executor { runnable -> runnable.run() }

    private lateinit var context: Context
    private lateinit var database: VaultDatabase
    private lateinit var repository: VaultRepository
    private lateinit var pinSecurityManager: PinSecurityManager
    private lateinit var launcherDisguiseManager: LauncherDisguiseManager
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: VaultViewModel
    private lateinit var vaultBlobsDir: File
    private lateinit var tempDecryptedDir: File
    private lateinit var viewerEphemeralDir: File
    private lateinit var cryptoEngine: CryptoEngine
    private var fakeNowMs: Long = 2_000_000L

    private fun generateTestKey(): SecretKey {
        val generator = KeyGenerator.getInstance("AES")
        generator.init(256)
        return generator.generateKey()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        vaultBlobsDir = File(context.filesDir, VaultRepository.VAULT_BLOBS_DIR)
        tempDecryptedDir = File(context.cacheDir, VaultRepository.DECRYPTED_TEMP_DIR)
        viewerEphemeralDir = File(context.cacheDir, VaultRepository.VIEWER_EPHEMERAL_DIR)

        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()
        viewerEphemeralDir.deleteRecursively()

        Robolectric.setupContentProvider(TestDocumentProvider::class.java, TestDocumentProvider.AUTHORITY)

        database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()

        val testKey = generateTestKey()
        val keystoreManager = KeystoreManager(testKeyProvider = { testKey })
        cryptoEngine = CryptoEngine(keystoreManager)
        repository = VaultRepository(
            context = context,
            vaultDao = database.vaultDao(),
            cryptoEngine = cryptoEngine,
            ioDispatcher = testDispatcher,
            fileUriResolver = { file -> Uri.fromFile(file) }
        )

        File(context.filesDir, PinSecurityManager.PIN_STATE_FILE_NAME).delete()
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        fakeNowMs = 2_000_000L
        pinSecurityManager = PinSecurityManager(
            context = context,
            keystoreManager = keystoreManager,
            clockMs = { fakeNowMs }
        )
        launcherDisguiseManager = LauncherDisguiseManager(context)

        viewModelStore = ViewModelStore()
        viewModel = ViewModelProvider(
            viewModelStore,
            VaultViewModel.provideFactory(
                repository = repository,
                biometricAuthManager = BiometricAuthManager(),
                pinSecurityManager = pinSecurityManager,
                ioDispatcher = testDispatcher,
                launcherDisguiseManager = launcherDisguiseManager
            )
        )[VaultViewModel::class.java]
    }

    @After
    fun tearDown() {
        if (::viewModelStore.isInitialized) {
            viewModelStore.clear()
        }
        if (::database.isInitialized) {
            database.close()
        }
        if (::vaultBlobsDir.isInitialized) {
            vaultBlobsDir.deleteRecursively()
        }
        if (::tempDecryptedDir.isInitialized) {
            tempDecryptedDir.deleteRecursively()
        }
        if (::viewerEphemeralDir.isInitialized) {
            viewerEphemeralDir.deleteRecursively()
        }
        File(context.filesDir, PinSecurityManager.PIN_STATE_FILE_NAME).delete()
        if (::launcherDisguiseManager.isInitialized) {
            launcherDisguiseManager.setCalculatorDisguiseEnabled(false)
        }
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        TestDocumentProvider.clearEntries()
        Dispatchers.resetMain()
    }

    private fun registerSafDocument(fileName: String, mimeType: String, content: ByteArray): Uri {
        val uri = Uri.parse("content://${TestDocumentProvider.AUTHORITY}/docs/$fileName")
        TestDocumentProvider.register(uri, fileName, mimeType, content.size.toLong())
        Shadows.shadowOf(context.contentResolver)
            .registerInputStream(uri, ByteArrayInputStream(content))
        return uri
    }

    @Test
    fun vaultStartsLockedAndUnlocksOnAuthenticationSuccess() {
        assertFalse(viewModel.uiState.value.isUnlocked)

        viewModel.onAuthenticationFailed("Biometric prompt cancelled.")
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertEquals("Biometric prompt cancelled.", viewModel.uiState.value.errorMessage)

        viewModel.onAuthenticationSucceeded()
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun importAndSearchFiltersDocumentsByNameAndMime() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()

        val nidUri = registerSafDocument(
            fileName = "NID_Card.pdf",
            mimeType = "application/pdf",
            content = "PDF-binary-payload".toByteArray()
        )
        val passportUri = registerSafDocument(
            fileName = "Passport_Scan.png",
            mimeType = "image/png",
            content = "PNG-binary-payload".toByteArray()
        )

        viewModel.importDocument(nidUri)
        assertNull(viewModel.uiState.value.errorMessage)
        viewModel.importDocument(passportUri)
        assertNull(viewModel.uiState.value.errorMessage)

        assertEquals(2, viewModel.uiState.value.files.size)

        // Filter by name substring (case-insensitive)
        viewModel.updateSearchQuery("nid")
        assertEquals(listOf("NID_Card.pdf"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        // Filter by MIME type substring
        viewModel.updateSearchQuery("image/png")
        assertEquals(listOf("Passport_Scan.png"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        // Blank search restores all items
        viewModel.updateSearchQuery("")
        assertEquals(2, viewModel.uiState.value.filteredFiles.size)
    }

    @Test
    fun requestOpenDocumentSetsPendingUriAndConsumeClearsIt() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val pdfUri = registerSafDocument(
            fileName = "Contract.pdf",
            mimeType = "application/pdf",
            content = "Signed contract bytes".toByteArray()
        )
        viewModel.importDocument(pdfUri)
        assertNull(viewModel.uiState.value.errorMessage)

        val storedPdf = viewModel.uiState.value.files.single()
        viewModel.requestOpenDocument(storedPdf.id)

        val pdfViewer = viewModel.uiState.value.activeViewerContent as? VaultViewerContent.PdfContent
        assertNotNull("Primary Open must open in-app PDF viewer", pdfViewer)
        assertNull("In-app open must not immediately fire external intent", viewModel.uiState.value.pendingViewUri)
        assertTrue("In-app PDF must not leak into decrypted_temp", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(pdfViewer!!.ephemeralSession.file.exists())

        viewModel.closeDocumentViewer()
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertFalse("Closing PDF viewer must delete ephemeral file", pdfViewer.ephemeralSession.file.exists())

        // Unsupported formats expose explicit external-app FileProvider fallback.
        val docxUri = registerSafDocument(
            fileName = "Agreement.docx",
            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            content = "DOCX-binary".toByteArray()
        )
        viewModel.importDocument(docxUri)
        val storedDocx = viewModel.uiState.value.files.first { it.originalName == "Agreement.docx" }
        viewModel.requestOpenDocument(storedDocx.id)
        assertTrue(viewModel.uiState.value.activeViewerContent is VaultViewerContent.UnsupportedContent)
        assertNull(viewModel.uiState.value.pendingViewUri)

        viewModel.openDocumentExternally(storedDocx.id)
        assertNotNull(viewModel.uiState.value.pendingViewUri)
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            viewModel.uiState.value.pendingViewMimeType
        )

        viewModel.consumePendingViewIntent()
        assertNull(viewModel.uiState.value.pendingViewUri)
        assertNull(viewModel.uiState.value.pendingViewMimeType)
    }

    @Test
    fun lockedVaultBlocksImportAndOpenActions() = runTest(testDispatcher) {
        assertFalse(viewModel.uiState.value.isUnlocked)
        val uri = registerSafDocument("Secret.txt", "text/plain", "Secret".toByteArray())

        viewModel.importDocument(uri)
        assertEquals(0, viewModel.uiState.value.files.size)
        assertNotNull(viewModel.uiState.value.errorMessage)

        viewModel.clearMessages()
        viewModel.requestOpenDocument("any-file-id")
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertNull(viewModel.uiState.value.pendingViewUri)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
    }

    @Test
    fun lockVaultWipesDecryptedTempFilesAndResetsLockState() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val pdfUri = registerSafDocument("Medical_Report.pdf", "application/pdf", "Confidential".toByteArray())
        val zipUri = registerSafDocument("Bundle.zip", "application/zip", "PK-archive".toByteArray())
        viewModel.importDocument(pdfUri)
        viewModel.importDocument(zipUri)
        assertNull(viewModel.uiState.value.errorMessage)

        val storedPdf = viewModel.uiState.value.files.first { it.originalName == "Medical_Report.pdf" }
        val storedZip = viewModel.uiState.value.files.first { it.originalName == "Bundle.zip" }

        // Open external fallback for zip (creates decrypted_temp) then open in-app PDF (creates viewer_ephemeral).
        viewModel.openDocumentExternally(storedZip.id)
        assertNotNull(viewModel.uiState.value.pendingViewUri)
        assertTrue(File(File(tempDecryptedDir, storedZip.id), "Bundle.zip").exists())

        viewModel.requestOpenDocument(storedPdf.id)
        val pdfContent = viewModel.uiState.value.activeViewerContent as VaultViewerContent.PdfContent
        assertTrue(pdfContent.ephemeralSession.file.exists())
        assertTrue(File(vaultBlobsDir, storedPdf.encryptedFileName).exists())

        viewModel.lockVault()

        assertFalse(viewModel.uiState.value.isUnlocked)
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertNull(viewModel.uiState.value.pendingViewUri)
        assertNull(viewModel.uiState.value.pendingViewMimeType)
        assertFalse("Ephemeral PDF must be deleted on lock", pdfContent.ephemeralSession.file.exists())
        assertTrue("viewer_ephemeral must be wiped on lock", viewerEphemeralDir.listFiles()?.isEmpty() ?: true)
        assertTrue("decrypted_temp must be wiped on lock", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue("Encrypted .dat blob must stay intact", File(vaultBlobsDir, storedPdf.encryptedFileName).exists())
        assertTrue("Encrypted .dat blob must stay intact", File(vaultBlobsDir, storedZip.encryptedFileName).exists())
    }

    @Test
    fun deleteDocumentRemovesItemFromUiState() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val uri = registerSafDocument("Temporary_Note.txt", "text/plain", "Note body".toByteArray())
        viewModel.importDocument(uri)
        assertNull(viewModel.uiState.value.errorMessage)

        val stored = viewModel.uiState.value.files.single()
        viewModel.deleteDocument(stored.id)

        // Soft-delete moves item to trashedFiles while keeping the encrypted .dat blob intact.
        assertTrue(viewModel.uiState.value.files.isEmpty())
        assertEquals(listOf(stored.id), viewModel.uiState.value.trashedFiles.map { it.id })
        assertTrue(File(vaultBlobsDir, stored.encryptedFileName).exists())

        // Permanent deletion wipes both trashed entry and encrypted .dat blob.
        viewModel.permanentlyDeleteTrashedFile(stored.id)
        assertTrue(viewModel.uiState.value.trashedFiles.isEmpty())
        assertFalse(File(vaultBlobsDir, stored.encryptedFileName).exists())
    }

    @Test
    fun setUpdateUnlockWithPinAndRemovePinLifecycle() = runTest(testDispatcher) {
        assertFalse(viewModel.uiState.value.isPinConfigured)

        // Setting or removing a PIN while locked must be blocked cleanly.
        viewModel.setVaultPin("1234", "1234")
        assertFalse(viewModel.uiState.value.isPinConfigured)
        assertNotNull(viewModel.uiState.value.errorMessage)

        viewModel.onAuthenticationSucceeded()
        viewModel.setVaultPin("2580", "2580")
        assertTrue(viewModel.uiState.value.isPinConfigured)
        assertNull(viewModel.uiState.value.errorMessage)

        // Update PIN while unlocked.
        viewModel.setVaultPin("654321", "654321")
        assertEquals("Custom vault PIN updated.", viewModel.uiState.value.statusMessage)

        // Lock vault and unlock via PIN keypad input helpers.
        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertTrue(viewModel.uiState.value.isPinConfigured)

        viewModel.togglePinEntryMode(true)
        assertTrue(viewModel.uiState.value.isPinEntryMode)
        "654320".forEach(viewModel::onPinDigitEntered)
        viewModel.onPinBackspace()
        viewModel.onPinDigitEntered('1')
        assertEquals("654321", viewModel.uiState.value.enteredPin)

        viewModel.submitEnteredPin()
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertEquals("", viewModel.uiState.value.enteredPin)
        assertFalse(viewModel.uiState.value.isPinEntryMode)
        assertNull(viewModel.uiState.value.errorMessage)

        // Remove PIN while unlocked and verify togglePinEntryMode rejects unconfigured PIN.
        viewModel.removeVaultPin()
        assertFalse(viewModel.uiState.value.isPinConfigured)
        viewModel.lockVault()
        viewModel.togglePinEntryMode(true)
        assertFalse(viewModel.uiState.value.isPinEntryMode)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun wrongPinAttemptsTriggerCooldownAndLockVaultResetsPinBuffers() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        viewModel.setVaultPin("1357", "1357")
        viewModel.lockVault()

        viewModel.togglePinEntryMode(true)
        repeat(4) { index ->
            viewModel.unlockWithPin("999$index")
            assertFalse(viewModel.uiState.value.isUnlocked)
            assertEquals(index + 1, viewModel.uiState.value.pinFailedAttempts)
            assertEquals(0, viewModel.uiState.value.pinCooldownRemainingSeconds)
        }

        // 5th consecutive wrong PIN enforces cooldown.
        viewModel.unlockWithPin("0000")
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertEquals(5, viewModel.uiState.value.pinFailedAttempts)
        assertTrue(viewModel.uiState.value.pinCooldownRemainingSeconds > 0)
        assertTrue(viewModel.uiState.value.errorMessage?.contains("Wait") == true)

        // Biometric unlock succeeds even during PIN cooldown and clears failure counters.
        viewModel.onAuthenticationSucceeded()
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertEquals(0, viewModel.uiState.value.pinFailedAttempts)
        assertEquals(0, viewModel.uiState.value.pinCooldownRemainingSeconds)

        // Partial keypad buffer and error message must clear completely when lockVault() runs.
        viewModel.lockVault()
        viewModel.togglePinEntryMode(true)
        viewModel.onPinDigitEntered('1')
        viewModel.onPinDigitEntered('3')
        viewModel.onAuthenticationFailed("Sample lock error")
        assertEquals("13", viewModel.uiState.value.enteredPin)
        assertNotNull(viewModel.uiState.value.errorMessage)

        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isPinEntryMode)
        assertEquals("", viewModel.uiState.value.enteredPin)
        assertNull(viewModel.uiState.value.errorMessage)
        assertFalse(viewModel.uiState.value.openPinSettingsRequested)
    }

    @Test
    fun requestOpenDocumentRoutesFormatsToZeroLeakInAppViewersAndClearsOnClose() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()

        val imageBytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val textBytes = "line1\nline2\nগোপনবক্স".toByteArray(Charsets.UTF_8)
        val audioBytes = "AUDIO-STREAM-BYTES".toByteArray(Charsets.UTF_8)
        val videoBytes = "VIDEO-STREAM-BYTES".toByteArray(Charsets.UTF_8)
        val apkBytes = "APK-ARCHIVE-BYTES".toByteArray(Charsets.UTF_8)

        viewModel.importDocument(registerSafDocument("Photo.png", "image/png", imageBytes))
        viewModel.importDocument(registerSafDocument("Notes.md", "application/octet-stream", textBytes))
        viewModel.importDocument(registerSafDocument("Voice.m4a", "audio/mp4", audioBytes))
        viewModel.importDocument(registerSafDocument("Clip.mp4", "video/mp4", videoBytes))
        viewModel.importDocument(registerSafDocument("Installer.apk", "application/vnd.android.package-archive", apkBytes))

        val byName = viewModel.uiState.value.files.associateBy { it.originalName }

        // 1. Image -> ImageContent, zero disk temp, zeroes bytes on closeDocumentViewer().
        viewModel.requestOpenDocument(byName.getValue("Photo.png").id)
        val imageContent = viewModel.uiState.value.activeViewerContent as VaultViewerContent.ImageContent
        assertArrayEquals(imageBytes, imageContent.bytes)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)
        viewModel.closeDocumentViewer()
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertTrue(imageContent.bytes.all { it == 0.toByte() })

        // 2. Markdown (.md with octet-stream MIME) -> TextContent, zero disk temp.
        viewModel.requestOpenDocument(byName.getValue("Notes.md").id)
        val textContent = viewModel.uiState.value.activeViewerContent as VaultViewerContent.TextContent
        assertEquals("line1\nline2\nগোপনবক্স", textContent.text)
        assertEquals(3, textContent.lineCount)
        assertFalse(textContent.isTruncated)
        viewModel.closeDocumentViewer()

        // 3. Audio -> MediaContent(isVideo = false) & ByteArrayMediaDataSource read + zero on close.
        viewModel.requestOpenDocument(byName.getValue("Voice.m4a").id)
        val audioContent = viewModel.uiState.value.activeViewerContent as VaultViewerContent.MediaContent
        assertFalse(audioContent.isVideo)
        val mediaSource = ByteArrayMediaDataSource(audioContent.bytes)
        assertEquals(audioBytes.size.toLong(), mediaSource.size)
        val readBuf = ByteArray(audioBytes.size)
        assertEquals(audioBytes.size, mediaSource.readAt(0L, readBuf, 0, readBuf.size))
        assertArrayEquals(audioBytes, readBuf)
        assertEquals(-1, mediaSource.readAt(audioBytes.size.toLong(), readBuf, 0, 4))
        mediaSource.close()
        assertEquals(-1, mediaSource.readAt(0L, readBuf, 0, 4))
        assertTrue(audioContent.bytes.all { it == 0.toByte() })
        viewModel.closeDocumentViewer()

        // 4. Video -> MediaContent(isVideo = true), zero temp files; lockVault clears buffer.
        viewModel.requestOpenDocument(byName.getValue("Clip.mp4").id)
        val videoContent = viewModel.uiState.value.activeViewerContent as VaultViewerContent.MediaContent
        assertTrue(videoContent.isVideo)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        viewModel.lockVault()
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertTrue(videoContent.bytes.all { it == 0.toByte() })

        // 5. Unsupported (.apk) -> UnsupportedContent without writing decrypted_temp until external request.
        viewModel.onAuthenticationSucceeded()
        viewModel.requestOpenDocument(byName.getValue("Installer.apk").id)
        assertTrue(viewModel.uiState.value.activeViewerContent is VaultViewerContent.UnsupportedContent)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertNull(viewModel.uiState.value.pendingViewUri)
    }

    @Test
    fun encryptedNotesFoldersLiveSearchAndLockReset() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()

        // 1. Create an encrypted private note inside folder "Recovery".
        viewModel.openNewNoteEditor()
        assertNotNull(viewModel.uiState.value.noteEditorState)
        assertNull(viewModel.uiState.value.noteEditorState?.documentId)

        viewModel.saveNote(
            title = "Recovery Keys",
            content = "primary-key-01\nগোপনবক্স",
            folderName = "Recovery"
        )
        assertNull(viewModel.uiState.value.noteEditorState)
        val noteEntity = viewModel.uiState.value.files.single()
        assertTrue(noteEntity.isNote)
        assertEquals("Recovery", noteEntity.folderName)
        assertEquals(listOf("Recovery"), viewModel.uiState.value.availableFolders)

        // 2. Import a PDF and move it into "Finance".
        viewModel.importDocument(registerSafDocument("TaxReceipt.pdf", "application/pdf", "%PDF-1.4\nReceipt".toByteArray()))
        val pdfEntity = viewModel.uiState.value.files.first { it.originalName == "TaxReceipt.pdf" }
        viewModel.updateItemFolder(pdfEntity.id, "Finance")
        assertEquals(listOf("Finance", "Recovery"), viewModel.uiState.value.availableFolders)

        // 3. Open the note in zero-leak TextContent reader, then edit and re-encrypt via openEditNoteEditor.
        viewModel.requestOpenDocument(noteEntity.id)
        val initialViewer = viewModel.uiState.value.activeViewerContent as VaultViewerContent.TextContent
        assertTrue(initialViewer.document.isNote)
        assertEquals("primary-key-01\nগোপনবক্স", initialViewer.text)

        viewModel.openEditNoteEditor(noteEntity.id)
        val editingState = viewModel.uiState.value.noteEditorState
        assertNotNull(editingState)
        assertEquals(noteEntity.id, editingState?.documentId)
        assertEquals("Recovery Keys", editingState?.title)
        assertEquals("primary-key-01\nগোপনবক্স", editingState?.body)

        viewModel.saveNote(
            title = "Recovery Keys Updated",
            content = "rotated-key-02",
            folderName = "Security"
        )
        assertNull(viewModel.uiState.value.noteEditorState)
        val refreshedViewer = viewModel.uiState.value.activeViewerContent as VaultViewerContent.TextContent
        assertEquals("Recovery Keys Updated", refreshedViewer.document.originalName)
        assertEquals("Security", refreshedViewer.document.folderName)
        assertEquals("rotated-key-02", refreshedViewer.text)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        viewModel.closeDocumentViewer()

        // 4. Verify folder filters ("All", "Notes", "Finance", "Security") + live search query.
        viewModel.selectFolderFilter(VaultUiState.NOTES_FILTER_TOKEN)
        assertEquals(listOf("Recovery Keys Updated"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter("Finance")
        assertEquals(listOf("TaxReceipt.pdf"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter(null)
        viewModel.updateSearchQuery("tax")
        assertEquals(listOf("TaxReceipt.pdf"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        // 5. lockVault() must reset searchQuery, selectedFolder, and any open noteEditorState.
        viewModel.openNewNoteEditor(defaultFolder = "Finance")
        assertNotNull(viewModel.uiState.value.noteEditorState)
        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertEquals("", viewModel.uiState.value.searchQuery)
        assertNull(viewModel.uiState.value.selectedFolder)
        assertNull(viewModel.uiState.value.noteEditorState)
        assertNull(viewModel.uiState.value.activeViewerContent)
    }

    @Test
    fun createEmptyFolderDoesNotTouchExistingFilesAndUnlockRecoversOrphanedBlobs() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        viewModel.importDocument(registerSafDocument("First.pdf", "application/pdf", "%PDF-1.4\nOne".toByteArray()))
        viewModel.importDocument(registerSafDocument("Second.txt", "text/plain", "Two".toByteArray()))

        assertTrue(viewModel.uiState.value.files.all { it.folderName == null })

        // Creating an empty folder adds folder chip while leaving all existing files unfiled.
        viewModel.createFolder("Legal")
        assertEquals(listOf("Legal"), viewModel.uiState.value.availableFolders)
        assertTrue(
            "Creating empty folder must never modify folderName on existing files",
            viewModel.uiState.value.files.all { it.folderName == null }
        )
        viewModel.selectFolderFilter("Legal")
        assertEquals("Legal", viewModel.uiState.value.selectedFolder)
        assertTrue(viewModel.uiState.value.filteredFiles.isEmpty())

        // Write an orphaned encrypted PDF blob on disk and lock/re-unlock to trigger recovery.
        viewModel.lockVault()
        vaultBlobsDir.mkdirs()
        val orphanPdf = "%PDF-1.6\nRecovered Orphan".toByteArray(Charsets.UTF_8)
        File(vaultBlobsDir, "ab12cd34-lost.dat").outputStream().use { out ->
            cryptoEngine.encryptStream(ByteArrayInputStream(orphanPdf), out)
        }

        viewModel.onAuthenticationSucceeded()
        assertEquals(3, viewModel.uiState.value.files.size)
        val recovered = viewModel.uiState.value.files.first { it.encryptedFileName == "ab12cd34-lost.dat" }
        assertEquals("Recovered_ab12cd34.pdf", recovered.originalName)
        assertEquals("application/pdf", recovered.mimeType)
        assertEquals("Recovered 1 previous vault file", viewModel.uiState.value.statusMessage)
    }

    @Test
    fun decoyPinUnlocksIsolatedSessionBlocksPinMutationsAndPersistsPanicToggle() = runTest(testDispatcher) {
        assertTrue(viewModel.uiState.value.isPanicLockEnabled)

        viewModel.onAuthenticationSucceeded()
        viewModel.setVaultPin("1122", "1122")
        viewModel.setDecoyPin("8899", "8899")
        assertTrue(viewModel.uiState.value.isDecoyPinConfigured)
        viewModel.saveNote(title = "Primary Secret", content = "real-secret-body", folderName = "Private")
        assertEquals(listOf("Primary Secret"), viewModel.uiState.value.files.map { it.originalName })

        // Persist panic toggle false and verify fresh ViewModel picks it up.
        viewModel.setPanicLockEnabled(false)
        assertFalse(viewModel.uiState.value.isPanicLockEnabled)
        assertFalse(repository.isPanicLockEnabled())
        val secondaryStore = ViewModelStore()
        try {
            val reloadedVm = ViewModelProvider(
                secondaryStore,
                VaultViewModel.provideFactory(
                    repository = repository,
                    pinSecurityManager = pinSecurityManager,
                    ioDispatcher = testDispatcher
                )
            )[VaultViewModel::class.java]
            assertFalse(reloadedVm.uiState.value.isPanicLockEnabled)
        } finally {
            secondaryStore.clear()
        }
        viewModel.setPanicLockEnabled(true)

        // Lock and unlock with Decoy PIN -> enters isolated decoy session.
        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isDecoySession)
        viewModel.unlockWithPin("8899")
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertTrue(viewModel.uiState.value.isDecoySession)
        assertTrue(viewModel.uiState.value.files.isEmpty())
        assertTrue(viewModel.uiState.value.availableFolders.isEmpty())

        // PIN/Decoy setup/removal mutations are blocked while unlocked in decoy mode.
        viewModel.setDecoyPin("5566", "5566")
        assertNotNull(viewModel.uiState.value.errorMessage)
        viewModel.removeVaultPin()
        assertTrue(pinSecurityManager.isPinConfigured())

        // Notes created in decoy mode appear only in decoy mode and disappear on lock/primary unlock.
        viewModel.saveNote(title = "Decoy Shopping", content = "bananas", folderName = "Groceries")
        assertEquals(listOf("Decoy Shopping"), viewModel.uiState.value.files.map { it.originalName })

        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isDecoySession)

        viewModel.unlockWithPin("1122")
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertFalse(viewModel.uiState.value.isDecoySession)
        assertEquals(listOf("Primary Secret"), viewModel.uiState.value.files.map { it.originalName })
        assertEquals(listOf("Private"), viewModel.uiState.value.availableFolders)
    }

    @Test
    fun screenProtectionAndCalculatorDisguiseEnforceAuthDecoyAndCooldownBoundaries() {
        assertTrue(viewModel.uiState.value.isScreenProtectionEnabled)
        assertFalse(viewModel.uiState.value.isCalculatorDisguiseEnabled)

        // Locked: toggling screen protection or calculator disguise is ignored cleanly.
        viewModel.setScreenProtectionEnabled(false)
        assertTrue(viewModel.uiState.value.isScreenProtectionEnabled)
        viewModel.setCalculatorDisguiseEnabled(true)
        assertFalse(viewModel.uiState.value.isCalculatorDisguiseEnabled)

        // Unlocked without PIN: Calculator disguise rejects activation; screen protection works.
        viewModel.onAuthenticationSucceeded()
        viewModel.setScreenProtectionEnabled(false)
        assertFalse(viewModel.uiState.value.isScreenProtectionEnabled)

        viewModel.setCalculatorDisguiseEnabled(true)
        assertFalse(viewModel.uiState.value.isCalculatorDisguiseEnabled)
        assertNotNull(viewModel.uiState.value.errorMessage)

        // Configure Primary & Decoy PIN, then enable Calculator disguise.
        viewModel.setVaultPin("2468", "2468")
        viewModel.setDecoyPin("1357", "1357")
        viewModel.setCalculatorDisguiseEnabled(true)
        assertTrue(viewModel.uiState.value.isCalculatorDisguiseEnabled)

        // Persists cleanly into a freshly initialized ViewModel.
        val secondaryStore = ViewModelStore()
        try {
            val reloadedVm = ViewModelProvider(
                secondaryStore,
                VaultViewModel.provideFactory(
                    repository = repository,
                    pinSecurityManager = pinSecurityManager,
                    ioDispatcher = testDispatcher,
                    launcherDisguiseManager = launcherDisguiseManager
                )
            )[VaultViewModel::class.java]
            assertFalse(reloadedVm.uiState.value.isScreenProtectionEnabled)
            assertTrue(reloadedVm.uiState.value.isCalculatorDisguiseEnabled)
        } finally {
            secondaryStore.clear()
        }

        // Wrong PIN submissions during disguise respect cooldown without surfacing vault error UI.
        viewModel.lockVault()
        repeat(5) { attempt ->
            var callbackUnlocked: Boolean? = null
            viewModel.submitPin("999$attempt") { unlocked ->
                callbackUnlocked = unlocked
            }
            assertEquals(false, callbackUnlocked)
            assertFalse(viewModel.uiState.value.isUnlocked)
            assertNull("Calculator disguise must not expose lock errors", viewModel.uiState.value.errorMessage)
        }
        assertTrue(viewModel.uiState.value.pinCooldownRemainingSeconds > 0)

        // Even valid PIN is blocked silently during active cooldown.
        var blockedResult: Boolean? = null
        viewModel.submitPin("2468") { unlocked -> blockedResult = unlocked }
        assertEquals(false, blockedResult)
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertNull(viewModel.uiState.value.errorMessage)

        // After cooldown elapses, Primary and Decoy PINs unlock via submitPin.
        fakeNowMs += 31_000L
        var decoyUnlocked: Boolean? = null
        viewModel.submitPin("1357") { unlocked -> decoyUnlocked = unlocked }
        assertEquals(true, decoyUnlocked)
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertTrue(viewModel.uiState.value.isDecoySession)

        // Decoy session must NOT alter Screen Protection or Calculator Disguise.
        viewModel.setScreenProtectionEnabled(true)
        assertFalse(viewModel.uiState.value.isScreenProtectionEnabled)
        viewModel.setCalculatorDisguiseEnabled(false)
        assertTrue(viewModel.uiState.value.isCalculatorDisguiseEnabled)

        // Unlock Primary -> removing Primary PIN disables Calculator Disguise automatically.
        viewModel.lockVault()
        var primaryUnlocked: Boolean? = null
        viewModel.submitPin("2468") { unlocked -> primaryUnlocked = unlocked }
        assertEquals(true, primaryUnlocked)
        assertFalse(viewModel.uiState.value.isDecoySession)

        viewModel.removeVaultPin()
        assertFalse(viewModel.uiState.value.isPinConfigured)
        assertFalse(viewModel.uiState.value.isCalculatorDisguiseEnabled)
        assertFalse(launcherDisguiseManager.isCalculatorDisguiseEnabled())
    }

    @Test
    fun privateCameraCaptureEncryptsInMemoryInheritsFolderIsolatesDecoyAndClearsCacheAndState() = runTest {
        val sampleJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 10, 20, 30, 0xFF.toByte(), 0xD9.toByte())

        // Locked: cannot open camera or save photo.
        viewModel.openPrivateCamera()
        assertFalse(viewModel.uiState.value.showPrivateCamera)
        val lockedPayload = sampleJpeg.copyOf()
        viewModel.saveCapturedPrivatePhoto(lockedPayload)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(lockedPayload.all { it == 0.toByte() })
        assertTrue(repository.getVaultFilesSnapshot(isDecoy = false).isEmpty())

        // Unlock primary vault and select special Notes filter token -> must NOT become folder name.
        viewModel.onAuthenticationSucceeded()
        viewModel.setVaultPin("1122", "1122")
        viewModel.setDecoyPin("8899", "8899")
        viewModel.selectFolderFilter(VaultUiState.NOTES_FILTER_TOKEN)
        viewModel.openPrivateCamera()
        assertTrue(viewModel.uiState.value.showPrivateCamera)

        val transientBytes = sampleJpeg.copyOf()
        viewModel.saveCapturedPrivatePhoto(transientBytes)
        assertFalse(viewModel.uiState.value.showPrivateCamera)
        assertFalse(viewModel.uiState.value.isCapturingPrivatePhoto)
        assertTrue("Transient captured JPEG array must be zeroed in finally", transientBytes.all { it == 0.toByte() })

        val primaryDocs = repository.getVaultFilesSnapshot(isDecoy = false)
        assertEquals(1, primaryDocs.size)
        val photo1 = primaryDocs.first()
        assertTrue(Regex("""^Private_Photo_\d{8}_\d{6}\.jpg$""").matches(photo1.originalName))
        assertEquals("image/jpeg", photo1.mimeType)
        assertNull("Special __NOTES__ token must not become a folder name", photo1.folderName)
        assertFalse(photo1.isNote)
        assertArrayEquals(sampleJpeg, repository.decryptDocumentBytes(photo1.id))
        assertTrue(File(vaultBlobsDir, photo1.encryptedFileName).exists())
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)
        assertFalse(context.cacheDir.walkTopDown().any { it.isFile && it.extension.equals("jpg", ignoreCase = true) })

        // Create and select folder -> captured photo inherits active folder.
        viewModel.createFolder("Passports")
        viewModel.selectFolderFilter("Passports")
        viewModel.saveCapturedPrivatePhoto(sampleJpeg.copyOf())
        val folderPhoto = repository.getVaultFilesSnapshot(isDecoy = false).first { it.id != photo1.id }
        assertEquals("Passports", folderPhoto.folderName)

        // lockVault immediately dismisses an active private camera overlay.
        viewModel.openPrivateCamera()
        assertTrue(viewModel.uiState.value.showPrivateCamera)
        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertFalse(viewModel.uiState.value.showPrivateCamera)
        assertFalse(viewModel.uiState.value.isCapturingPrivatePhoto)

        // Decoy session capture stays isolated under isDecoy = true.
        viewModel.unlockWithPin("8899")
        assertTrue(viewModel.uiState.value.isDecoySession)
        viewModel.openPrivateCamera()
        assertTrue(viewModel.uiState.value.showPrivateCamera)
        val decoyBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 77, 88, 0xFF.toByte(), 0xD9.toByte())
        viewModel.saveCapturedPrivatePhoto(decoyBytes.copyOf())
        val decoyDocs = repository.getVaultFilesSnapshot(isDecoy = true)
        assertEquals(1, decoyDocs.size)
        assertArrayEquals(decoyBytes, repository.decryptDocumentBytes(decoyDocs.first().id))
        assertEquals(2, repository.getVaultFilesSnapshot(isDecoy = false).size)
    }

    @Test
    fun breakInAuditLogAndIntruderSnapHandleStandardAndCalculatorPinsAndDecoyIsolation() = runTest {
        assertFalse(viewModel.uiState.value.isIntruderSnapEnabled)
        assertTrue(viewModel.uiState.value.breakInLogs.isEmpty())

        // Locked: cannot toggle Intruder Selfie or clear logs.
        viewModel.setIntruderSnapEnabled(true)
        assertFalse(viewModel.uiState.value.isIntruderSnapEnabled)

        // Unlock primary -> configure Primary & Decoy PIN + enable Intruder Selfie.
        viewModel.onAuthenticationSucceeded()
        viewModel.setVaultPin("2468", "2468")
        viewModel.setDecoyPin("1357", "1357")
        viewModel.setIntruderSnapEnabled(true)
        assertTrue(viewModel.uiState.value.isIntruderSnapEnabled)

        // Lock and fail 3 times via standard PIN keypad path -> triggers capture at 3rd failure.
        viewModel.lockVault()
        viewModel.togglePinEntryMode(true)
        "0001".forEach(viewModel::onPinDigitEntered)
        viewModel.submitEnteredPin()
        assertNull(viewModel.uiState.value.pendingIntruderCaptureLogId)

        "0002".forEach(viewModel::onPinDigitEntered)
        viewModel.submitEnteredPin()
        assertNull(viewModel.uiState.value.pendingIntruderCaptureLogId)

        "0003".forEach(viewModel::onPinDigitEntered)
        viewModel.submitEnteredPin()
        val thirdLogId = viewModel.uiState.value.pendingIntruderCaptureLogId
        assertNotNull("3rd consecutive failed PIN must queue intruder capture", thirdLogId)
        assertTrue(viewModel.uiState.value.breakInLogs.isEmpty())

        // Attach JPEG bytes captured for log #3 -> stored only in primary vault & zeroed.
        val snapJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 11, 22, 33, 0xFF.toByte(), 0xD9.toByte())
        val mutableSnap = snapJpeg.copyOf()
        viewModel.onIntruderPhotoCaptured(thirdLogId!!, mutableSnap)
        assertNull(viewModel.uiState.value.pendingIntruderCaptureLogId)
        assertTrue(mutableSnap.all { it == 0.toByte() })

        // Failures 4 and 5 -> 5th triggers cooldown lockout flag in audit log.
        viewModel.unlockWithPin("0004")
        viewModel.unlockWithPin("0005")
        val logsSnapshot = repository.observeBreakInLogs().first()
        assertEquals(5, logsSnapshot.size)
        assertTrue(logsSnapshot.first().triggeredLockout)
        val linkedSnapId = logsSnapshot.first { it.id == thirdLogId }.vaultFileId
        assertNotNull(linkedSnapId)

        // Advance clock past cooldown, unlock DECOY session -> audit logs & toggles stay completely hidden/blocked.
        fakeNowMs += 31_000L
        viewModel.submitPin("1357")
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertTrue(viewModel.uiState.value.isDecoySession)
        assertTrue("Decoy session must not expose primary break-in logs", viewModel.uiState.value.breakInLogs.isEmpty())
        assertTrue("Decoy session must not list primary intruder snap file", viewModel.uiState.value.files.isEmpty())
        viewModel.setIntruderSnapEnabled(false)
        assertTrue(viewModel.uiState.value.isIntruderSnapEnabled)
        viewModel.clearBreakInLogs()
        assertEquals(5, repository.observeBreakInLogs().first().size)
        viewModel.openBreakInSnap(linkedSnapId!!)
        assertNull(viewModel.uiState.value.activeViewerContent)

        // Unlock Primary via Calculator Disguise mode -> another 3 failed submitPin attempts trigger another snap cleanly.
        viewModel.lockVault()
        viewModel.submitPin("2468")
        assertFalse(viewModel.uiState.value.isDecoySession)
        viewModel.setCalculatorDisguiseEnabled(true)
        viewModel.lockVault()

        viewModel.submitPin("9001")
        viewModel.submitPin("9002")
        assertNull(viewModel.uiState.value.pendingIntruderCaptureLogId)
        viewModel.submitPin("9003")
        assertNotNull("Calculator disguise failed PINs must share break-in & snap pipeline", viewModel.uiState.value.pendingIntruderCaptureLogId)
        assertNull(viewModel.uiState.value.errorMessage)
        viewModel.consumePendingIntruderCapture()
        assertNull(viewModel.uiState.value.pendingIntruderCaptureLogId)

        // Unlock Primary again -> break-in logs visible, View Snap opens zero-leak viewer, missing snap shows clear status.
        viewModel.submitPin("2468")
        assertTrue(viewModel.uiState.value.isUnlocked)
        assertFalse(viewModel.uiState.value.isDecoySession)
        assertEquals(8, viewModel.uiState.value.breakInLogs.size)

        viewModel.openBreakInSnap(linkedSnapId)
        assertTrue(viewModel.uiState.value.activeViewerContent is VaultViewerContent.ImageContent)
        viewModel.closeDocumentViewer()

        viewModel.deleteDocument(linkedSnapId)
        viewModel.openBreakInSnap(linkedSnapId)
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertNotNull(viewModel.uiState.value.statusMessage)

        viewModel.clearBreakInLogs()
        assertTrue(viewModel.uiState.value.breakInLogs.isEmpty())
        viewModel.setCalculatorDisguiseEnabled(false)
    }

    @Test
    fun recycleBinRestorePermanentDeleteEmptyTrashDecoyIsolationAndUnlockAutoPurge() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        viewModel.setVaultPin("1234", "1234")
        viewModel.setDecoyPin("9876", "9876")

        // Create primary items and a decoy item.
        viewModel.createFolder("Contracts")
        viewModel.saveNote(title = "PrimaryDoc", content = "Primary Secret", folderName = "Contracts")
        viewModel.saveNote(title = "SecondDoc", content = "Keep Or Empty", folderName = null)
        val primaryDoc = viewModel.uiState.value.files.first { it.originalName == "PrimaryDoc" }
        val secondDoc = viewModel.uiState.value.files.first { it.originalName == "SecondDoc" }

        // Soft-delete PrimaryDoc -> moves to trashedFiles, then restore back cleanly.
        viewModel.deleteDocument(primaryDoc.id)
        assertEquals(listOf(secondDoc.id), viewModel.uiState.value.files.map { it.id })
        assertEquals(listOf(primaryDoc.id), viewModel.uiState.value.trashedFiles.map { it.id })
        assertTrue(File(vaultBlobsDir, primaryDoc.encryptedFileName).exists())

        viewModel.restoreTrashedFile(primaryDoc.id)
        assertTrue(viewModel.uiState.value.trashedFiles.isEmpty())
        assertEquals(setOf(primaryDoc.id, secondDoc.id), viewModel.uiState.value.files.map { it.id }.toSet())

        // Re-trash both primary items, then switch to Decoy session -> primary trashedFiles must stay isolated.
        viewModel.deleteDocument(primaryDoc.id)
        viewModel.deleteDocument(secondDoc.id)
        assertEquals(2, viewModel.uiState.value.trashedFiles.size)

        viewModel.lockVault()
        assertTrue("lockVault() must clear trashedFiles from UI state", viewModel.uiState.value.trashedFiles.isEmpty())

        viewModel.unlockWithPin("9876")
        assertTrue(viewModel.uiState.value.isDecoySession)
        assertTrue("Decoy session must not see primary trashedFiles", viewModel.uiState.value.trashedFiles.isEmpty())

        viewModel.saveNote(title = "DecoyTrashItem", content = "Decoy", folderName = null)
        val decoyDoc = viewModel.uiState.value.files.single()
        viewModel.deleteDocument(decoyDoc.id)
        assertEquals(listOf(decoyDoc.id), viewModel.uiState.value.trashedFiles.map { it.id })

        // Cross-mode permanent delete must fail silently / keep primary trash untouched.
        viewModel.permanentlyDeleteTrashedFile(primaryDoc.id)
        assertTrue(File(vaultBlobsDir, primaryDoc.encryptedFileName).exists())

        // Empty decoy trash leaves primary trashed items intact.
        viewModel.emptyTrash()
        assertTrue(viewModel.uiState.value.trashedFiles.isEmpty())
        assertFalse(File(vaultBlobsDir, decoyDoc.encryptedFileName).exists())
        assertTrue(File(vaultBlobsDir, primaryDoc.encryptedFileName).exists())

        // Mark PrimaryDoc as expired (>30 days old) and unlock primary -> auto-purged automatically on unlock.
        val expiredDeletedAt = System.currentTimeMillis() - (VaultRepository.TRASH_RETENTION_MILLIS + 10_000L)
        database.vaultDao().updateDeletedAt(primaryDoc.id, expiredDeletedAt)

        viewModel.lockVault()
        viewModel.unlockWithPin("1234")
        assertFalse(viewModel.uiState.value.isDecoySession)
        assertFalse("Expired trashed blob must be auto-purged on unlock", File(vaultBlobsDir, primaryDoc.encryptedFileName).exists())
        assertEquals(listOf(secondDoc.id), viewModel.uiState.value.trashedFiles.map { it.id })

        // Empty remaining primary trash.
        viewModel.emptyTrash()
        assertTrue(viewModel.uiState.value.trashedFiles.isEmpty())
        assertFalse(File(vaultBlobsDir, secondDoc.encryptedFileName).exists())
    }

    @Test
    fun requestOpenDocumentShowsInstantLoadingPreviewAndCancelsCleanlyOnCloseOrLock() = runTest {
        val pausedIoDispatcher = StandardTestDispatcher(testScheduler)
        val slowRepo = VaultRepository(
            context = context,
            vaultDao = database.vaultDao(),
            cryptoEngine = cryptoEngine,
            ioDispatcher = pausedIoDispatcher,
            fileUriResolver = { file -> Uri.fromFile(file) }
        )
        val slowStore = ViewModelStore()
        try {
            val slowVm = ViewModelProvider(
                slowStore,
                VaultViewModel.provideFactory(
                    repository = slowRepo,
                    biometricAuthManager = BiometricAuthManager(),
                    pinSecurityManager = pinSecurityManager,
                    ioDispatcher = pausedIoDispatcher
                )
            )[VaultViewModel::class.java]

            val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
            val savedImage = slowRepo.importDecryptedBytes(
                originalName = "HighRes_Photo.png",
                mimeType = "image/png",
                payload = pngBytes
            )
            slowVm.onAuthenticationSucceeded()
            advanceUntilIdle()

            // Immediately upon tapping a document, preview loading opens synchronously before IO finishes.
            slowVm.requestOpenDocument(savedImage.id)
            assertTrue(slowVm.uiState.value.isLoadingPreview)
            assertEquals(savedImage.id, slowVm.uiState.value.loadingPreviewDocument?.id)
            assertNull(slowVm.uiState.value.activeViewerContent)

            // Advancing IO completes decryption and populates activeViewerContent cleanly.
            advanceUntilIdle()
            assertFalse(slowVm.uiState.value.isLoadingPreview)
            assertNull(slowVm.uiState.value.loadingPreviewDocument)
            assertTrue(slowVm.uiState.value.activeViewerContent is VaultViewerContent.ImageContent)
            slowVm.closeDocumentViewer()

            // Cancelling while still decrypting cleanly resets loading state without surfacing stale viewer.
            slowVm.requestOpenDocument(savedImage.id)
            assertTrue(slowVm.uiState.value.isLoadingPreview)
            slowVm.closeDocumentViewer()
            advanceUntilIdle()
            assertFalse(slowVm.uiState.value.isLoadingPreview)
            assertNull(slowVm.uiState.value.loadingPreviewDocument)
            assertNull(slowVm.uiState.value.activeViewerContent)

            // Locking vault mid-load also cancels cleanly and wipes loading state.
            slowVm.requestOpenDocument(savedImage.id)
            assertTrue(slowVm.uiState.value.isLoadingPreview)
            slowVm.lockVault()
            advanceUntilIdle()
            assertFalse(slowVm.uiState.value.isUnlocked)
            assertFalse(slowVm.uiState.value.isLoadingPreview)
            assertNull(slowVm.uiState.value.loadingPreviewDocument)
            assertNull(slowVm.uiState.value.activeViewerContent)
        } finally {
            slowStore.clear()
        }
    }

    @Test
    fun mediaFilterChipsFilterByMimeTypeAndNeverWriteVirtualTokensToRoom() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()

        assertTrue(VaultUiState.isVirtualFilterToken(VaultUiState.NOTES_FILTER_TOKEN))
        assertTrue(VaultUiState.isVirtualFilterToken(VaultUiState.IMAGES_FILTER_TOKEN))
        assertTrue(VaultUiState.isVirtualFilterToken(VaultUiState.VIDEOS_FILTER_TOKEN))
        assertTrue(VaultUiState.isVirtualFilterToken(VaultUiState.AUDIO_FILTER_TOKEN))
        assertTrue(VaultUiState.isVirtualFilterToken(VaultUiState.DOCUMENTS_FILTER_TOKEN))
        assertFalse(VaultUiState.isVirtualFilterToken(null))
        assertFalse(VaultUiState.isVirtualFilterToken("Trips"))

        val imageUri = registerSafDocument("Photo.jpg", "image/jpeg", byteArrayOf(1, 2, 3))
        val videoUri = registerSafDocument("Clip.mp4", "video/mp4", byteArrayOf(4, 5, 6))
        val audioUri = registerSafDocument("VoiceMemo.mp3", "audio/mpeg", byteArrayOf(7, 8, 9))
        val pdfUri = registerSafDocument("Tax2026.pdf", "application/pdf", "%PDF-1.7".toByteArray())

        viewModel.importDocument(imageUri)
        viewModel.importDocument(videoUri)
        viewModel.importDocument(audioUri)
        viewModel.importDocument(pdfUri)
        viewModel.saveNote("Wallet Seed", "word1 word2")

        viewModel.selectFolderFilter(VaultUiState.IMAGES_FILTER_TOKEN)
        assertEquals(VaultUiState.IMAGES_FILTER_TOKEN, viewModel.uiState.value.selectedFolder)
        assertEquals(listOf("Photo.jpg"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter(VaultUiState.VIDEOS_FILTER_TOKEN)
        assertEquals(VaultUiState.VIDEOS_FILTER_TOKEN, viewModel.uiState.value.selectedFolder)
        assertEquals(listOf("Clip.mp4"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter(VaultUiState.AUDIO_FILTER_TOKEN)
        assertEquals(VaultUiState.AUDIO_FILTER_TOKEN, viewModel.uiState.value.selectedFolder)
        assertEquals(listOf("VoiceMemo.mp3"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter(VaultUiState.DOCUMENTS_FILTER_TOKEN)
        assertEquals(VaultUiState.DOCUMENTS_FILTER_TOKEN, viewModel.uiState.value.selectedFolder)
        assertEquals(listOf("Tax2026.pdf"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter(VaultUiState.NOTES_FILTER_TOKEN)
        assertEquals(VaultUiState.NOTES_FILTER_TOKEN, viewModel.uiState.value.selectedFolder)
        assertEquals(listOf("Wallet Seed"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        // Selecting a virtual media chip must NEVER write virtual tokens into Room.
        viewModel.selectFolderFilter(VaultUiState.IMAGES_FILTER_TOKEN)
        viewModel.openNewNoteEditor()
        assertNull(viewModel.uiState.value.noteEditorState?.folderName)
        viewModel.saveNote("Virtual Filter Note", "Safe content", folderName = VaultUiState.IMAGES_FILTER_TOKEN)
        viewModel.saveCapturedPrivatePhoto(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 5, 6, 0xFF.toByte(), 0xD9.toByte()))
        val extraImageUri = registerSafDocument("Scan.png", "image/png", byteArrayOf(9, 10, 11))
        viewModel.importDocument(extraImageUri)

        val storedNote = viewModel.uiState.value.files.first { it.originalName == "Virtual Filter Note" }
        val storedScan = viewModel.uiState.value.files.first { it.originalName == "Scan.png" }
        val storedCapture = viewModel.uiState.value.files.first { it.originalName.startsWith("Private_Photo_") }
        assertNull(storedNote.folderName)
        assertNull(storedScan.folderName)
        assertNull(storedCapture.folderName)
        assertFalse(VaultUiState.IMAGES_FILTER_TOKEN in viewModel.uiState.value.availableFolders)

        // Selecting a real folder is still inherited cleanly on import.
        viewModel.createFolder("Trips")
        viewModel.selectFolderFilter("Trips")
        val ticketUri = registerSafDocument("Ticket.pdf", "application/pdf", "%PDF-ticket".toByteArray())
        viewModel.importDocument(ticketUri)
        val storedTicket = viewModel.uiState.value.files.first { it.originalName == "Ticket.pdf" }
        assertEquals("Trips", storedTicket.folderName)
    }

    @Test
    fun gridViewTogglePersistsPreferenceCachesThumbnailsInMemoryAndClearsOnLockOrListSwitch() = runTest(testDispatcher) {
        val pdfStubBitmap = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888)
        val gridStore = ViewModelStore()
        try {
            val gridVm = ViewModelProvider(
                gridStore,
                VaultViewModel.provideFactory(
                    repository = repository,
                    biometricAuthManager = BiometricAuthManager(),
                    pinSecurityManager = pinSecurityManager,
                    ioDispatcher = testDispatcher,
                    launcherDisguiseManager = launcherDisguiseManager,
                    pdfThumbnailRenderer = { _, pdfBytes, _ ->
                        if (pdfBytes.decodeToString().startsWith("%PDF-")) pdfStubBitmap else null
                    }
                )
            )[VaultViewModel::class.java]

            assertFalse(gridVm.uiState.value.isGridView)
            assertFalse(repository.isGridViewEnabled())

            gridVm.onAuthenticationSucceeded()
            gridVm.toggleViewMode()
            assertTrue(gridVm.uiState.value.isGridView)
            assertTrue(repository.isGridViewEnabled())

            val sourceBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val pngBytes = ByteArrayOutputStream().use { out ->
                sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            sourceBitmap.recycle()

            val imageUri = registerSafDocument("Grid_Photo.png", "image/png", pngBytes)
            val pdfUri = registerSafDocument("Grid_Contract.pdf", "application/pdf", "%PDF-1.7".toByteArray())
            gridVm.importDocument(imageUri)
            gridVm.importDocument(pdfUri)
            gridVm.saveNote("Grid Secret Note", "First line\nSecond line of secret note")

            val imageDoc = gridVm.uiState.value.files.first { it.originalName == "Grid_Photo.png" }
            val pdfDoc = gridVm.uiState.value.files.first { it.originalName == "Grid_Contract.pdf" }
            val noteDoc = gridVm.uiState.value.files.first { it.isNote }

            gridVm.requestGridThumbnail(imageDoc)
            gridVm.requestGridThumbnail(pdfDoc)
            gridVm.requestGridThumbnail(noteDoc)

            assertNotNull(gridVm.uiState.value.gridThumbnails[imageDoc.id])
            assertEquals(pdfStubBitmap, gridVm.uiState.value.gridThumbnails[pdfDoc.id])
            assertEquals(
                "First line Second line of secret note",
                gridVm.uiState.value.gridNotePreviews[noteDoc.id]
            )
            assertTrue(
                "Grid thumbnails must never write files to viewer_ephemeral cache",
                viewerEphemeralDir.listFiles().isNullOrEmpty()
            )
            assertTrue(
                "Grid thumbnails must never write files to decrypted_temp cache",
                tempDecryptedDir.listFiles().isNullOrEmpty()
            )

            // Switching back to List View clears in-memory caches immediately.
            gridVm.toggleViewMode()
            assertFalse(gridVm.uiState.value.isGridView)
            assertFalse(repository.isGridViewEnabled())
            assertTrue(gridVm.uiState.value.gridThumbnails.isEmpty())
            assertTrue(gridVm.uiState.value.gridNotePreviews.isEmpty())

            // Re-enable Grid View, repopulate cache, and verify lockVault() wipes caches & blocks decoding.
            gridVm.setGridView(true)
            gridVm.requestGridThumbnail(imageDoc)
            gridVm.requestGridThumbnail(noteDoc)
            assertFalse(gridVm.uiState.value.gridThumbnails.isEmpty())

            gridVm.lockVault()
            assertFalse(gridVm.uiState.value.isUnlocked)
            assertTrue(gridVm.uiState.value.gridThumbnails.isEmpty())
            assertTrue(gridVm.uiState.value.gridNotePreviews.isEmpty())
            gridVm.requestGridThumbnail(imageDoc)
            assertTrue(gridVm.uiState.value.gridThumbnails.isEmpty())

            // Fresh ViewModel restores persisted isGridView == true preference.
            val restoredStore = ViewModelStore()
            try {
                val restoredVm = ViewModelProvider(
                    restoredStore,
                    VaultViewModel.provideFactory(
                        repository = repository,
                        biometricAuthManager = BiometricAuthManager(),
                        pinSecurityManager = pinSecurityManager,
                        ioDispatcher = testDispatcher
                    )
                )[VaultViewModel::class.java]
                assertTrue(restoredVm.uiState.value.isGridView)
            } finally {
                restoredStore.clear()
            }
        } finally {
            gridStore.clear()
        }
    }

    @Test
    fun allTabGroupsCategoriesAndFoldersWithDrillDownAndFolderRenameDelete() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        viewModel.createFolder("Legal")

        val imgUri = registerSafDocument("photo.png", "image/png", byteArrayOf(1, 2, 3))
        val pdfUri = registerSafDocument("deed.pdf", "application/pdf", "%PDF-1.7".toByteArray())
        val audioUri = registerSafDocument("voice.mp3", "audio/mpeg", byteArrayOf(4, 5, 6))
        viewModel.importDocument(imgUri)
        viewModel.importDocument(audioUri)
        viewModel.saveNote("Seed Note", "secret seed text", folderName = "Legal")

        viewModel.selectFolderFilter("Legal")
        viewModel.importDocument(pdfUri)
        viewModel.selectFolderFilter(null)

        // 1. On All tab with blank query -> symmetric Category & Folder overview with live counts.
        assertTrue(viewModel.uiState.value.isShowingCategoryOverview)
        val categories = viewModel.uiState.value.categoryOverviews.associate { it.token to it.itemCount }
        assertEquals(1, categories[VaultUiState.IMAGES_FILTER_TOKEN])
        assertEquals(0, categories[VaultUiState.VIDEOS_FILTER_TOKEN])
        assertEquals(1, categories[VaultUiState.AUDIO_FILTER_TOKEN])
        assertEquals(1, categories[VaultUiState.DOCUMENTS_FILTER_TOKEN])
        assertEquals(1, categories[VaultUiState.NOTES_FILTER_TOKEN])
        assertEquals(listOf(VaultFolderOverview("Legal", 2)), viewModel.uiState.value.folderOverviews)

        // 2. Selecting any category or folder or searching exits overview cleanly and drills down.
        viewModel.selectFolderFilter(VaultUiState.DOCUMENTS_FILTER_TOKEN)
        assertFalse(viewModel.uiState.value.isShowingCategoryOverview)
        assertEquals(listOf("deed.pdf"), viewModel.uiState.value.filteredFiles.map { it.originalName })

        viewModel.selectFolderFilter(null)
        assertTrue(viewModel.uiState.value.isShowingCategoryOverview)

        viewModel.updateSearchQuery("voice")
        assertFalse(viewModel.uiState.value.isShowingCategoryOverview)
        assertEquals(listOf("voice.mp3"), viewModel.uiState.value.filteredFiles.map { it.originalName })
        viewModel.updateSearchQuery("")
        assertTrue(viewModel.uiState.value.isShowingCategoryOverview)

        // 3. Rename & delete folder keep encrypted files intact.
        viewModel.renameFolder("Legal", "Contracts")
        assertEquals(listOf(VaultFolderOverview("Contracts", 2)), viewModel.uiState.value.folderOverviews)
        viewModel.selectFolderFilter("Contracts")
        assertEquals(2, viewModel.uiState.value.filteredFiles.size)

        viewModel.deleteFolder("Contracts")
        assertTrue(viewModel.uiState.value.folderOverviews.isEmpty())
        assertTrue(viewModel.uiState.value.isShowingCategoryOverview)
        assertEquals(4, viewModel.uiState.value.files.size)
    }

    class TestDocumentProvider : ContentProvider() {
        private data class Entry(val name: String, val mimeType: String, val size: Long)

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

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0

        companion object {
            const val AUTHORITY = "com.cactus.goponbox.testdocs"
            private val entries = mutableMapOf<String, Entry>()

            fun register(uri: Uri, name: String, mimeType: String, size: Long) {
                entries[uri.toString()] = Entry(name, mimeType, size)
            }

            fun clearEntries() {
                entries.clear()
            }
        }
    }
}
