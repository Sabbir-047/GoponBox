package com.cactus.goponbox.e2e

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import java.io.ByteArrayOutputStream
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorManager
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.MainActivity
import com.cactus.goponbox.R
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.BiometricAuthManager
import com.cactus.goponbox.security.CryptoEngine
import com.cactus.goponbox.security.IntruderSnapCapturer
import com.cactus.goponbox.security.KeystoreManager
import com.cactus.goponbox.security.LauncherDisguiseManager
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.security.VaultBackupManager
import com.cactus.goponbox.ui.VaultFolderOverview
import com.cactus.goponbox.ui.VaultUiState
import com.cactus.goponbox.ui.VaultViewModel
import com.cactus.goponbox.ui.VaultViewerContent
import com.cactus.goponbox.ui.VaultViewerFormat
import com.cactus.goponbox.ui.classifyViewerFormat
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.Executor
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import org.robolectric.shadows.ShadowSensor

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VaultEndToEndTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val directExecutor = Executor { runnable -> runnable.run() }

    private lateinit var context: Context
    private lateinit var database: VaultDatabase
    private lateinit var repository: VaultRepository
    private lateinit var pinSecurityManager: PinSecurityManager
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: VaultViewModel
    private lateinit var vaultBlobsDir: File
    private lateinit var tempDecryptedDir: File
    private lateinit var viewerEphemeralDir: File
    private lateinit var cryptoEngine: CryptoEngine
    private var fakeNowMs: Long = 3_000_000L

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

        Robolectric.setupContentProvider(E2eDocumentProvider::class.java, E2eDocumentProvider.AUTHORITY)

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
        fakeNowMs = 3_000_000L
        pinSecurityManager = PinSecurityManager(
            context = context,
            keystoreManager = keystoreManager,
            clockMs = { fakeNowMs }
        )

        viewModelStore = ViewModelStore()
        viewModel = ViewModelProvider(
            viewModelStore,
            VaultViewModel.provideFactory(
                repository = repository,
                biometricAuthManager = BiometricAuthManager(),
                pinSecurityManager = pinSecurityManager,
                ioDispatcher = testDispatcher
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
        context.getSharedPreferences("goponbox_security_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        E2eDocumentProvider.clearEntries()
        Dispatchers.resetMain()
    }

    private fun registerSafDocument(
        docId: String,
        fileName: String,
        mimeType: String,
        content: ByteArray
    ): Uri {
        val uri = Uri.parse("content://${E2eDocumentProvider.AUTHORITY}/items/$docId")
        E2eDocumentProvider.register(uri, fileName, mimeType, content.size.toLong())
        Shadows.shadowOf(context.contentResolver)
            .registerInputStream(uri, ByteArrayInputStream(content))
        return uri
    }

    @Test
    fun fullVaultLifecycleUnlockImportSearchOpenLockAndReopen() = runTest(testDispatcher) {
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().get()
        assertTrue(
            "MainActivity window must enforce FLAG_SECURE",
            (activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        )
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)

        assertFalse(viewModel.uiState.value.isUnlocked)
        viewModel.onAuthenticationSucceeded()
        assertTrue(viewModel.uiState.value.isUnlocked)

        val taxBytes = "Annual Tax Summary 2026 — Confidential".toByteArray(Charsets.UTF_8)
        val passportBytes = "Passport-Image-Binary".toByteArray(Charsets.UTF_8)

        viewModel.importDocument(registerSafDocument("1", "Tax_2026.txt", "text/plain", taxBytes))
        viewModel.importDocument(registerSafDocument("2", "Passport.pdf", "application/pdf", passportBytes))
        assertEquals(2, viewModel.uiState.value.files.size)

        viewModel.updateSearchQuery("tax")
        val filtered = viewModel.uiState.value.filteredFiles
        assertEquals(1, filtered.size)
        val taxEntity = filtered.single()

        viewModel.requestOpenDocument(taxEntity.id)
        val textContent = viewModel.uiState.value.activeViewerContent as? VaultViewerContent.TextContent
        assertNotNull("Text file must open inside in-app viewer", textContent)
        assertEquals("Annual Tax Summary 2026 — Confidential", textContent?.text)
        assertNull("Primary Open must not trigger external intent directly", viewModel.uiState.value.pendingViewUri)
        assertTrue("In-memory text open must not leave files in decrypted_temp", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        viewModel.closeDocumentViewer()

        // Explicit external handoff prepares scoped FileProvider temp preview for fallback viewing.
        viewModel.openDocumentExternally(taxEntity.id)
        val openUri = viewModel.uiState.value.pendingViewUri
        assertNotNull(openUri)
        assertEquals("text/plain", viewModel.uiState.value.pendingViewMimeType)

        val tempFile = File(File(tempDecryptedDir, taxEntity.id), "Tax_2026.txt")
        assertTrue(tempFile.exists())
        assertArrayEquals(taxBytes, tempFile.readBytes())
        viewModel.consumePendingViewIntent()

        // Lock wipes decrypted_temp & viewer_ephemeral while keeping encrypted .dat blobs intact
        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)
        assertTrue(File(vaultBlobsDir, taxEntity.encryptedFileName).exists())

        // Re-unlock and reopen cleanly in-app and via external fallback
        viewModel.onAuthenticationSucceeded()
        viewModel.requestOpenDocument(taxEntity.id)
        assertTrue(viewModel.uiState.value.activeViewerContent is VaultViewerContent.TextContent)
        viewModel.openDocumentExternally(taxEntity.id)
        assertNotNull(viewModel.uiState.value.pendingViewUri)
        assertArrayEquals(taxBytes, File(File(tempDecryptedDir, taxEntity.id), "Tax_2026.txt").readBytes())
    }

    @Test
    fun duplicateFilenameImportsRemainIsolatedAndIndependentlyDeletable() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()

        val firstContent = "Bank Statement January 2026".toByteArray(Charsets.UTF_8)
        val secondContent = "Bank Statement February 2026 — Updated".toByteArray(Charsets.UTF_8)

        viewModel.importDocument(registerSafDocument("dup-a", "Statement.pdf", "application/pdf", firstContent))
        viewModel.importDocument(registerSafDocument("dup-b", "Statement.pdf", "application/pdf", secondContent))

        val files = viewModel.uiState.value.files
        assertEquals(2, files.size)
        val first = files.first { it.fileSizeBytes == firstContent.size.toLong() }
        val second = files.first { it.fileSizeBytes == secondContent.size.toLong() }

        assertNotEquals(first.id, second.id)
        assertNotEquals(first.encryptedFileName, second.encryptedFileName)
        assertTrue(File(vaultBlobsDir, first.encryptedFileName).exists())
        assertTrue(File(vaultBlobsDir, second.encryptedFileName).exists())

        // Open both duplicate-named files simultaneously via external fallback without collision
        viewModel.openDocumentExternally(first.id)
        viewModel.consumePendingViewIntent()
        viewModel.openDocumentExternally(second.id)
        viewModel.consumePendingViewIntent()

        val firstTemp = File(File(tempDecryptedDir, first.id), "Statement.pdf")
        val secondTemp = File(File(tempDecryptedDir, second.id), "Statement.pdf")
        assertArrayEquals(firstContent, firstTemp.readBytes())
        assertArrayEquals(secondContent, secondTemp.readBytes())

        // Soft-delete first copy -> moves to trashedFiles, wipes firstTemp, keeps .dat blob until permanent delete
        viewModel.deleteDocument(first.id)
        assertEquals(listOf(second.id), viewModel.uiState.value.files.map { it.id })
        assertEquals(listOf(first.id), viewModel.uiState.value.trashedFiles.map { it.id })
        assertFalse(firstTemp.exists())
        assertTrue(File(vaultBlobsDir, first.encryptedFileName).exists())
        assertTrue(File(vaultBlobsDir, second.encryptedFileName).exists())
        assertArrayEquals(secondContent, secondTemp.readBytes())

        // Permanently delete trashed first copy -> wipes .dat blob while leaving second untouched
        viewModel.permanentlyDeleteTrashedFile(first.id)
        assertTrue(viewModel.uiState.value.trashedFiles.isEmpty())
        assertFalse(File(vaultBlobsDir, first.encryptedFileName).exists())
        assertTrue(File(vaultBlobsDir, second.encryptedFileName).exists())
        assertArrayEquals(secondContent, secondTemp.readBytes())
    }

    @Test
    fun emptyFileImportAndRoundTripSucceedsCleanly() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val emptyUri = registerSafDocument("empty-1", "Empty_Marker.txt", "text/plain", ByteArray(0))

        viewModel.importDocument(emptyUri)
        assertNull(viewModel.uiState.value.errorMessage)

        val stored = viewModel.uiState.value.files.single()
        assertEquals(0L, stored.fileSizeBytes)

        val blobFile = File(vaultBlobsDir, stored.encryptedFileName)
        assertTrue(blobFile.exists())
        assertTrue("Encrypted 0-byte payload still requires header + 16-byte GCM tag", blobFile.length() >= 30L)

        viewModel.requestOpenDocument(stored.id)
        assertNull(viewModel.uiState.value.errorMessage)
        val emptyTextViewer = viewModel.uiState.value.activeViewerContent as? VaultViewerContent.TextContent
        assertNotNull(emptyTextViewer)
        assertEquals("", emptyTextViewer?.text)
        assertEquals(0, emptyTextViewer?.lineCount)

        viewModel.openDocumentExternally(stored.id)
        assertNotNull(viewModel.uiState.value.pendingViewUri)

        val decryptedFile = File(File(tempDecryptedDir, stored.id), "Empty_Marker.txt")
        assertTrue(decryptedFile.exists())
        assertEquals(0L, decryptedFile.length())
    }

    @Test
    fun corruptedBlobEndToEndFailsWithoutLeavingPlaintextTempFile() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val payload = "Tamper-protected sensitive contract".toByteArray(Charsets.UTF_8)
        viewModel.importDocument(registerSafDocument("tamper-1", "Deed.pdf", "application/pdf", payload))

        val stored = viewModel.uiState.value.files.single()
        val blobFile = File(vaultBlobsDir, stored.encryptedFileName)
        val corrupted = blobFile.readBytes()
        val index = CryptoEngine.HEADER_SIZE_BYTES + 3
        corrupted[index] = (corrupted[index].toInt() xor 0x7F).toByte()
        blobFile.writeBytes(corrupted)

        viewModel.requestOpenDocument(stored.id)
        assertNull(viewModel.uiState.value.activeViewerContent)
        assertNotNull("Corrupted blob must surface an error message", viewModel.uiState.value.errorMessage)
        assertTrue("No partial ephemeral PDF may remain", viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

        viewModel.clearMessages()
        viewModel.openDocumentExternally(stored.id)
        assertNull(viewModel.uiState.value.pendingViewUri)
        assertNotNull("Corrupted blob must surface an error message", viewModel.uiState.value.errorMessage)
        assertTrue("No partial plaintext temp file may remain", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
    }

    @Test
    fun rapidLockUnlockCyclesLeaveCleanState() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val bytes = "Cycle test payload".toByteArray(Charsets.UTF_8)
        viewModel.importDocument(registerSafDocument("cycle-1", "Cycle.txt", "text/plain", bytes))
        val stored = viewModel.uiState.value.files.single()

        repeat(5) {
            if (!viewModel.uiState.value.isUnlocked) {
                viewModel.onAuthenticationSucceeded()
            }
            viewModel.requestOpenDocument(stored.id)
            assertTrue(viewModel.uiState.value.activeViewerContent is VaultViewerContent.TextContent)
            viewModel.openDocumentExternally(stored.id)
            assertNotNull(viewModel.uiState.value.pendingViewUri)
            viewModel.consumePendingViewIntent()

            viewModel.lockVault()
            assertFalse(viewModel.uiState.value.isUnlocked)
            assertFalse(viewModel.uiState.value.isImporting)
            assertNull(viewModel.uiState.value.activeViewerContent)
            assertNull(viewModel.uiState.value.pendingViewUri)
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
            assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)
            assertTrue(File(vaultBlobsDir, stored.encryptedFileName).exists())
        }
    }

    @Test
    fun manifestAndFileProviderSecurityInvariantsHold() {
        assertEquals(
            "allowBackup must be disabled in AndroidManifest.xml",
            0,
            context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )

        val providerInfo = context.packageManager.resolveContentProvider(
            "${context.packageName}.fileprovider",
            PackageManager.GET_META_DATA
        )
        assertNotNull("Scoped FileProvider must be registered", providerInfo)
        assertEquals(FileProvider::class.java.name, providerInfo?.name)
        assertFalse("FileProvider must not be exported", providerInfo?.exported ?: true)
        assertTrue("FileProvider must allow temporary URI grants", providerInfo?.grantUriPermissions ?: false)

        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = packageInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse(requested.contains(Manifest.permission.READ_EXTERNAL_STORAGE))
        assertFalse(requested.contains(Manifest.permission.WRITE_EXTERNAL_STORAGE))
        assertFalse(requested.contains("android.permission.MANAGE_EXTERNAL_STORAGE"))

        assertEquals(R.mipmap.ic_launcher, context.applicationInfo.icon)
        val launcherDrawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
        val roundLauncherDrawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)
        assertTrue("Launcher icon must resolve as AdaptiveIconDrawable", launcherDrawable is AdaptiveIconDrawable)
        assertTrue("Round launcher icon must resolve as AdaptiveIconDrawable", roundLauncherDrawable is AdaptiveIconDrawable)
        val adaptiveIcon = launcherDrawable as AdaptiveIconDrawable
        assertNotNull(adaptiveIcon.background)
        assertNotNull(adaptiveIcon.foreground)
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_monochrome))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_goponbox_emblem))
    }

    @Test
    fun documentPickerHandoffPreservesUnlockedStateAndCompletesImportWhileNormalStopLocks() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(repository)
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            activityViewModel.onAuthenticationSucceeded()
            assertTrue(activityViewModel.uiState.value.isUnlocked)

            // 1. Launch real SAF OpenDocument picker -> exercises ActivityResultRegistry requestCode
            //    and FragmentActivity compatibility, then system moves MainActivity to onStop()
            val pickedUri = registerSafDocument(
                docId = "picker-1",
                fileName = "Picker_Doc.pdf",
                mimeType = "application/pdf",
                content = "Picked PDF bytes".toByteArray()
            )
            activity.launchOpenDocumentPicker()
            val startedForResult = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull("OpenDocument launcher must dispatch ACTION_OPEN_DOCUMENT", startedForResult)
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, startedForResult.intent.action)
            assertNull(
                "Launching SAF OpenDocument must not throw 16-bit requestCode error",
                activityViewModel.uiState.value.errorMessage
            )

            controller.pause().stop()

            assertTrue(
                "Vault must remain unlocked when onStop() runs during active SAF document picker",
                activityViewModel.uiState.value.isUnlocked
            )

            // 2. User returns with picked URI -> result callback fires before resume
            controller.restart().start()
            activity.onDocumentPickerResult(pickedUri)
            controller.resume()

            assertTrue(activityViewModel.uiState.value.isUnlocked)
            assertNull(activityViewModel.uiState.value.errorMessage)
            assertEquals(1, activityViewModel.uiState.value.files.size)
            assertEquals("Picker_Doc.pdf", activityViewModel.uiState.value.files.single().originalName)

            // 3. Populate decrypted_temp directly, then normal backgrounding (without picker or
            //    external viewer) must lock the vault and wipe decrypted_temp
            val imported = activityViewModel.uiState.value.files.single()
            assertTrue(repository.prepareTempDecryptedUri(imported.id).isSuccess)
            assertTrue(File(File(tempDecryptedDir, imported.id), "Picker_Doc.pdf").exists())

            controller.pause().stop()

            assertFalse(
                "Normal onStop() without active picker or external viewer must lock the vault " +
                    "(picker=${activity.isLaunchingDocumentPicker}, viewer=${activity.isLaunchingExternalViewer}, " +
                    "state=${activity.lifecycle.currentState})",
                activityViewModel.uiState.value.isUnlocked
            )
            assertTrue("decrypted_temp must be wiped on normal stop", tempDecryptedDir.listFiles()?.isEmpty() ?: true)

            controller.destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun documentPickerAndImportExceptionsSurfaceErrorWithoutCrashingActivity() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(repository)
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            activityViewModel.onAuthenticationSucceeded()

            // Picker launch failure must reset guard and surface error without crashing
            activity.launchDocumentPickerSafely {
                throw ActivityNotFoundException("No document picker installed")
            }
            assertFalse(activity.isLaunchingDocumentPicker)
            assertTrue(activityViewModel.uiState.value.isUnlocked)
            assertTrue(
                activityViewModel.uiState.value.errorMessage?.contains("No document picker installed") == true
            )

            // Unreadable ContentResolver URI must surface error and leave isImporting=false
            val unreadableUri = Uri.parse("content://${E2eDocumentProvider.AUTHORITY}/items/missing-stream")
            activity.launchDocumentPickerSafely { }
            activity.onDocumentPickerResult(unreadableUri)

            assertFalse(activityViewModel.uiState.value.isImporting)
            assertNotNull(activityViewModel.uiState.value.errorMessage)
            assertTrue(activityViewModel.uiState.value.files.isEmpty())

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun restoreToDeviceFlowKeepsVaultUnlockedAcrossCreateDocumentPickerAndRemovesItem() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(repository)
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            activityViewModel.onAuthenticationSucceeded()

            val originalPayload = "Important deed PDF content for restore".toByteArray(Charsets.UTF_8)
            val sourceUri = registerSafDocument("restore-1", "Property_Deed.pdf", "application/pdf", originalPayload)
            activityViewModel.importDocument(sourceUri)
            val imported = activityViewModel.uiState.value.files.single()

            // Request restore -> Activity launches ACTION_CREATE_DOCUMENT pre-filled with name & MIME
            activityViewModel.requestRestoreDocument(imported.id)
            assertEquals(imported, activityViewModel.uiState.value.pendingRestoreDocument)
            activityViewModel.consumePendingRestoreRequest()
            activity.launchRestoreDocumentPicker(imported)
            val startedIntent = Shadows.shadowOf(activity).nextStartedActivityForResult?.intent
            assertNotNull("CreateDocument launcher must dispatch ACTION_CREATE_DOCUMENT", startedIntent)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, startedIntent?.action)
            assertEquals("application/pdf", startedIntent?.type)
            assertEquals("Property_Deed.pdf", startedIntent?.getStringExtra(Intent.EXTRA_TITLE))
            assertTrue(activity.isLaunchingDocumentPicker)

            // Activity goes to onStop() while save picker is visible -> must remain unlocked
            controller.pause().stop()
            assertTrue(
                "Vault must stay unlocked during CreateDocument restore picker",
                activityViewModel.uiState.value.isUnlocked
            )

            // User selects destination URI -> decrypt directly to URI, wipe vault entry & .dat blob
            val destFile = File(context.cacheDir, "restored_output_deed.pdf").apply { delete() }
            val destUri = Uri.fromFile(destFile)
            controller.restart().start()
            activity.onRestorePickerResult(Activity.RESULT_OK, destUri)
            controller.resume()

            assertTrue(activityViewModel.uiState.value.isUnlocked)
            assertNull(activityViewModel.uiState.value.errorMessage)
            assertEquals(
                "Restored 'Property_Deed.pdf' to device storage.",
                activityViewModel.uiState.value.statusMessage
            )
            assertArrayEquals(originalPayload, destFile.readBytes())
            assertTrue("Vault files must be empty after restoring sole item", activityViewModel.uiState.value.files.isEmpty())
            assertFalse("Encrypted .dat blob must be removed after restore", File(vaultBlobsDir, imported.encryptedFileName).exists())
            assertTrue("Restore must never create plaintext temp files in decrypted_temp", tempDecryptedDir.listFiles()?.isEmpty() ?: true)

            destFile.delete()
            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun systemMediaDeleteDialogGuardKeepsVaultUnlockedOnStop() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(repository)
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            activityViewModel.onAuthenticationSucceeded()
            val sourceUri = registerSafDocument("media-1", "Photo.jpg", "image/jpeg", "JPEG-data".toByteArray())
            activityViewModel.importDocument(sourceUri)

            // Simulate non-MediaStore provider fallback status
            assertEquals(
                com.cactus.goponbox.ui.VaultViewModel.MANUAL_DELETE_STATUS,
                activityViewModel.uiState.value.statusMessage
            )

            // Verify onMediaDeleteDialogResult updates status cleanly for both approved & cancelled
            activity.onMediaDeleteDialogResult(Activity.RESULT_OK)
            assertEquals(
                "Moved document into vault and deleted original.",
                activityViewModel.uiState.value.statusMessage
            )

            activity.onMediaDeleteDialogResult(Activity.RESULT_CANCELED)
            assertEquals(
                com.cactus.goponbox.ui.VaultViewModel.MANUAL_DELETE_STATUS,
                activityViewModel.uiState.value.statusMessage
            )

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun customPinSetupUnlockCooldownAndRemovalEndToEnd() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
            val activityViewModel = controller.get().viewModel

            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertFalse(activityViewModel.uiState.value.isPinConfigured)

            // Unlock with biometric authentication and set custom 6-digit PIN.
            activityViewModel.onAuthenticationSucceeded(openPinSettings = true)
            assertTrue(activityViewModel.uiState.value.openPinSettingsRequested)
            activityViewModel.consumeOpenPinSettingsRequest()
            activityViewModel.setVaultPin("864209", "864209")
            assertTrue(activityViewModel.uiState.value.isPinConfigured)

            // Import a document inside the vault.
            val payload = "PIN-protected document bytes".toByteArray(Charsets.UTF_8)
            val sourceUri = registerSafDocument("pin-doc-1", "Tax_Return.pdf", "application/pdf", payload)
            activityViewModel.importDocument(sourceUri)
            assertEquals(1, activityViewModel.uiState.value.files.size)

            // Backgrounding MainActivity locks the vault and resets any transient PIN state.
            controller.pause().stop()
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertFalse(activityViewModel.uiState.value.isPinEntryMode)
            assertEquals("", activityViewModel.uiState.value.enteredPin)

            // Resume on lock screen, unlock cleanly with the configured custom PIN.
            controller.restart().start().resume()
            activityViewModel.togglePinEntryMode(true)
            assertTrue(activityViewModel.uiState.value.isPinEntryMode)
            "864209".forEach(activityViewModel::onPinDigitEntered)
            activityViewModel.submitEnteredPin()
            assertTrue(activityViewModel.uiState.value.isUnlocked)
            assertEquals(1, activityViewModel.uiState.value.files.size)

            // Lock again, exhaust 5 wrong PIN attempts to verify cooldown blocks even valid PIN.
            activityViewModel.lockVault()
            activityViewModel.togglePinEntryMode(true)
            repeat(5) { attempt ->
                activityViewModel.unlockWithPin("00000$attempt")
            }
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertEquals(5, activityViewModel.uiState.value.pinFailedAttempts)
            assertTrue(activityViewModel.uiState.value.pinCooldownRemainingSeconds > 0)

            // Even the valid PIN cannot unlock during cooldown.
            activityViewModel.unlockWithPin("864209")
            assertFalse(activityViewModel.uiState.value.isUnlocked)

            // Advancing clock past cooldown allows valid PIN unlock and clears attempts, then remove PIN.
            fakeNowMs += PinSecurityManager.COOLDOWN_DURATION_MS
            activityViewModel.unlockWithPin("864209")
            assertTrue(activityViewModel.uiState.value.isUnlocked)
            assertEquals(0, activityViewModel.uiState.value.pinFailedAttempts)

            activityViewModel.removeVaultPin()
            assertFalse(activityViewModel.uiState.value.isPinConfigured)
            assertFalse(pinSecurityManager.isPinConfigured())

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun inAppViewerZeroLeakFormatsAndLockCleanupEndToEnd() = runTest(testDispatcher) {
        assertEquals(VaultViewerFormat.IMAGE, classifyViewerFormat("image/jpeg", "pic.jpg"))
        assertEquals(VaultViewerFormat.PDF, classifyViewerFormat("application/pdf", "deed.pdf"))
        assertEquals(VaultViewerFormat.TEXT, classifyViewerFormat("application/json", "cfg.json"))
        assertEquals(VaultViewerFormat.TEXT, classifyViewerFormat("application/octet-stream", "events.log"))
        assertEquals(VaultViewerFormat.AUDIO, classifyViewerFormat("audio/mpeg", "voice.mp3"))
        assertEquals(VaultViewerFormat.VIDEO, classifyViewerFormat("video/mp4", "clip.mp4"))
        assertEquals(VaultViewerFormat.UNSUPPORTED, classifyViewerFormat("application/zip", "archive.zip"))
        assertEquals(
            VaultViewerFormat.UNSUPPORTED,
            classifyViewerFormat("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "budget.xlsx")
        )

        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume()
            val activityViewModel = controller.get().viewModel

            activityViewModel.onAuthenticationSucceeded()

            val pdfPayload = "%PDF-1.5\nE2E PDF payload\n".toByteArray(Charsets.UTF_8)
            val sheetPayload = "XLSX-archive-payload".toByteArray(Charsets.UTF_8)
            activityViewModel.importDocument(registerSafDocument("e2e-pdf", "Deed.pdf", "application/pdf", pdfPayload))
            activityViewModel.importDocument(
                registerSafDocument(
                    "e2e-xlsx",
                    "Budget.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    sheetPayload
                )
            )

            val pdfEntity = activityViewModel.uiState.value.files.first { it.originalName == "Deed.pdf" }
            val xlsxEntity = activityViewModel.uiState.value.files.first { it.originalName == "Budget.xlsx" }

            // Open PDF -> viewer_ephemeral holds temporary PDF while unlocked, zero leak into decrypted_temp.
            activityViewModel.requestOpenDocument(pdfEntity.id)
            val pdfContent = activityViewModel.uiState.value.activeViewerContent as VaultViewerContent.PdfContent
            assertTrue(pdfContent.ephemeralSession.file.exists())
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)

            // Normal MainActivity stop locks vault and immediately deletes active ephemeral PDF.
            controller.pause().stop()
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertNull(activityViewModel.uiState.value.activeViewerContent)
            assertFalse("Activity stop lock must wipe ephemeral PDF", pdfContent.ephemeralSession.file.exists())
            assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

            // Re-unlock, open .xlsx -> UnsupportedContent without temp file until explicit external open.
            controller.restart().start().resume()
            activityViewModel.onAuthenticationSucceeded()
            activityViewModel.requestOpenDocument(xlsxEntity.id)
            assertTrue(activityViewModel.uiState.value.activeViewerContent is VaultViewerContent.UnsupportedContent)
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
            assertNull(activityViewModel.uiState.value.pendingViewUri)

            activityViewModel.openDocumentExternally(xlsxEntity.id)
            assertNotNull(activityViewModel.uiState.value.pendingViewUri)
            assertTrue(File(File(tempDecryptedDir, xlsxEntity.id), "Budget.xlsx").exists())
            activityViewModel.consumePendingViewIntent()

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun gboxBackupExportAndImportPickerLifecyclePreservesUnlockAndRestoresVault() = runTest(testDispatcher) {
        val backupFile = File(context.cacheDir, "e2e-export-vault.gbox")
        backupFile.delete()
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            activityViewModel.onAuthenticationSucceeded()
            assertTrue(activityViewModel.uiState.value.isUnlocked)

            val pdfBytes = "%PDF-1.4\n1 0 obj\nIdentity Payload\n".toByteArray(Charsets.UTF_8)
            val txtBytes = "Vault recovery instructions — confidential".toByteArray(Charsets.UTF_8)
            activityViewModel.importDocument(registerSafDocument("b1", "National_ID.pdf", "application/pdf", pdfBytes))
            activityViewModel.importDocument(registerSafDocument("b2", "Recovery_Notes.txt", "text/plain", txtBytes))
            assertEquals(2, activityViewModel.uiState.value.files.size)

            // 1. Export backup -> SAF CREATE_DOCUMENT picker keeps vault unlocked across onStop().
            activityViewModel.requestBackupExport("strong-passphrase-1", "strong-passphrase-1")
            val exportFileName = activityViewModel.uiState.value.pendingBackupExportFileName
            assertNotNull(exportFileName)
            assertTrue(exportFileName!!.startsWith("goponbox-backup-"))
            assertTrue(exportFileName.endsWith(".gbox"))
            activityViewModel.consumePendingBackupExportRequest()
            assertNull(activityViewModel.uiState.value.pendingBackupExportFileName)

            activity.launchBackupExportPicker(exportFileName)
            val exportPickerRequest = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull("Backup export picker intent must be launched", exportPickerRequest)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, exportPickerRequest.intent.action)
            assertEquals("application/octet-stream", exportPickerRequest.intent.type)
            assertEquals(exportFileName, exportPickerRequest.intent.getStringExtra(Intent.EXTRA_TITLE))

            controller.pause().stop()
            assertTrue(
                "Launching .gbox export picker must keep vault unlocked across onStop()",
                activityViewModel.uiState.value.isUnlocked
            )
            controller.restart().start().resume()

            val backupUri = Uri.fromFile(backupFile)
            activity.onBackupExportPickerResult(Activity.RESULT_OK, backupUri)
            assertFalse(activityViewModel.uiState.value.isBackingUp)
            assertTrue(backupFile.exists())
            val archiveBytes = backupFile.readBytes()
            assertTrue("Encrypted .gbox archive must exceed binary header length", archiveBytes.size > 33)
            assertArrayEquals(VaultBackupManager.MAGIC_BYTES, archiveBytes.copyOfRange(0, 4))
            assertEquals(VaultBackupManager.FORMAT_VERSION, archiveBytes[4])

            // 2. Wipe existing vault entries, then launch import picker -> preserves unlock across onStop().
            activityViewModel.uiState.value.files.toList().forEach { entity ->
                activityViewModel.deleteDocument(entity.id)
            }
            assertTrue(activityViewModel.uiState.value.files.isEmpty())

            activityViewModel.requestBackupImportPicker()
            assertTrue(activityViewModel.uiState.value.pendingBackupImportPicker)
            activityViewModel.consumePendingBackupImportPicker()
            assertFalse(activityViewModel.uiState.value.pendingBackupImportPicker)

            activity.launchBackupImportPicker()
            val importPickerRequest = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull("Backup import picker intent must be launched", importPickerRequest)
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, importPickerRequest.intent.action)

            controller.pause().stop()
            assertTrue(
                "Launching .gbox import picker must keep vault unlocked across onStop()",
                activityViewModel.uiState.value.isUnlocked
            )
            controller.restart().start().resume()

            activity.onBackupImportPickerResult(backupUri)
            assertEquals(backupUri, activityViewModel.uiState.value.pendingBackupImportUri)

            // 3. Wrong passphrase rejects restore safely without altering empty vault.
            activityViewModel.confirmBackupImport("wrong-passphrase")
            assertNotNull(activityViewModel.uiState.value.errorMessage)
            assertTrue(activityViewModel.uiState.value.files.isEmpty())
            assertEquals(backupUri, activityViewModel.uiState.value.pendingBackupImportUri)
            activityViewModel.clearMessages()

            // 4. Correct passphrase restores all items with exact decrypted bytes.
            activityViewModel.confirmBackupImport("strong-passphrase-1")
            assertNull(activityViewModel.uiState.value.errorMessage)
            assertNull(activityViewModel.uiState.value.pendingBackupImportUri)
            assertFalse(activityViewModel.uiState.value.isRestoringBackup)

            val restoredFiles = activityViewModel.uiState.value.files
            assertEquals(2, restoredFiles.size)
            val restoredPdf = restoredFiles.first { it.originalName == "National_ID.pdf" }
            val restoredTxt = restoredFiles.first { it.originalName == "Recovery_Notes.txt" }
            assertArrayEquals(pdfBytes, repository.decryptDocumentBytes(restoredPdf.id))
            assertArrayEquals(txtBytes, repository.decryptDocumentBytes(restoredTxt.id))

            activityViewModel.lockVault()
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertNull(activityViewModel.uiState.value.pendingBackupImportUri)
            assertNull(activityViewModel.uiState.value.pendingBackupExportFileName)

            controller.pause().stop().destroy()
        } finally {
            backupFile.delete()
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun encryptedNoteCreationFolderSearchFilteringAndLockResetEndToEnd() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activityViewModel = controller.get().viewModel

            activityViewModel.onAuthenticationSucceeded()
            assertTrue(activityViewModel.uiState.value.isUnlocked)

            // 1. Create an encrypted note inside "Recovery" folder.
            activityViewModel.openNewNoteEditor()
            assertNotNull(activityViewModel.uiState.value.noteEditorState)
            activityViewModel.saveNote(
                title = "Master Recovery Note",
                content = "Line A\nLine B — secret",
                folderName = "Recovery"
            )
            assertNull(activityViewModel.uiState.value.noteEditorState)

            val noteEntity = activityViewModel.uiState.value.files.single()
            assertTrue(noteEntity.isNote)
            assertEquals("Recovery", noteEntity.folderName)
            assertEquals("text/plain", noteEntity.mimeType)

            // 2. Import a PDF and move it to folder "Finance".
            val pdfBytes = "%PDF-1.4\nTax Return".toByteArray(Charsets.UTF_8)
            activityViewModel.importDocument(
                registerSafDocument("e2e-tax", "Tax_2026.pdf", "application/pdf", pdfBytes)
            )
            val pdfEntity = activityViewModel.uiState.value.files.first { it.originalName == "Tax_2026.pdf" }
            activityViewModel.updateItemFolder(pdfEntity.id, "Finance")
            assertEquals(listOf("Finance", "Recovery"), activityViewModel.uiState.value.availableFolders)

            // 3. Open the note in zero-leak in-app viewer -> edit & re-encrypt -> viewer refreshes cleanly.
            activityViewModel.requestOpenDocument(noteEntity.id)
            val readerState = activityViewModel.uiState.value.activeViewerContent as VaultViewerContent.TextContent
            assertTrue(readerState.document.isNote)
            assertEquals("Line A\nLine B — secret", readerState.text)

            activityViewModel.openEditNoteEditor(noteEntity.id)
            assertEquals(noteEntity.id, activityViewModel.uiState.value.noteEditorState?.documentId)
            activityViewModel.saveNote(
                title = "Master Recovery v2",
                content = "Rotated vault secret",
                folderName = "Security"
            )
            val updatedReader = activityViewModel.uiState.value.activeViewerContent as VaultViewerContent.TextContent
            assertEquals("Master Recovery v2", updatedReader.document.originalName)
            assertEquals("Security", updatedReader.document.folderName)
            assertEquals("Rotated vault secret", updatedReader.text)
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
            activityViewModel.closeDocumentViewer()

            // 4. Filter by Notes, folder, and live search query together.
            activityViewModel.selectFolderFilter(VaultUiState.NOTES_FILTER_TOKEN)
            assertEquals(listOf("Master Recovery v2"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })

            activityViewModel.selectFolderFilter("Finance")
            assertEquals(listOf("Tax_2026.pdf"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })

            activityViewModel.selectFolderFilter(null)
            activityViewModel.updateSearchQuery("Security")
            assertEquals(listOf("Master Recovery v2"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })

            // 5. Locking while search & note editor are active clears transient state and keeps ciphertexts intact.
            activityViewModel.openNewNoteEditor()
            assertNotNull(activityViewModel.uiState.value.noteEditorState)
            activityViewModel.lockVault()
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertEquals("", activityViewModel.uiState.value.searchQuery)
            assertNull(activityViewModel.uiState.value.selectedFolder)
            assertNull(activityViewModel.uiState.value.noteEditorState)

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun emptyFolderCreationAndOrphanBlobRecoveryEndToEnd() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activityViewModel = controller.get().viewModel

            activityViewModel.onAuthenticationSucceeded()
            activityViewModel.importDocument(
                registerSafDocument("e2e-keep", "Original.pdf", "application/pdf", "%PDF-1.4\nKeep".toByteArray())
            )
            assertEquals(1, activityViewModel.uiState.value.files.size)
            assertNull(activityViewModel.uiState.value.files.first().folderName)

            // 1. Creating an empty folder via createFolder adds chip cleanly and leaves first file untouched.
            activityViewModel.createFolder("Archives")
            assertEquals(listOf("Archives"), activityViewModel.uiState.value.availableFolders)
            assertNull(activityViewModel.uiState.value.files.first().folderName)

            // 2. Orphaned encrypted PNG blob on disk is auto-recovered upon vault unlock.
            activityViewModel.lockVault()
            vaultBlobsDir.mkdirs()
            val pngPayload = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00)
            File(vaultBlobsDir, "legacy99.dat").outputStream().use { out ->
                cryptoEngine.encryptStream(ByteArrayInputStream(pngPayload), out)
            }

            activityViewModel.onAuthenticationSucceeded()
            val allFiles = activityViewModel.uiState.value.files
            assertEquals(2, allFiles.size)
            val recoveredPng = allFiles.first { it.encryptedFileName == "legacy99.dat" }
            assertEquals("Recovered_legacy99.png", recoveredPng.originalName)
            assertEquals("image/png", recoveredPng.mimeType)
            assertArrayEquals(pngPayload, repository.decryptDocumentBytes(recoveredPng.id))
            assertEquals("Recovered 1 previous vault file", activityViewModel.uiState.value.statusMessage)
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun decoyPinIsolationAndFaceDownPanicLockSensorLifecycleEndToEnd() = runTest(testDispatcher) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER)
        Shadows.shadowOf(sensorManager).addSensor(Sensor.TYPE_ACCELEROMETER, accelerometer)

        fun buildAccelEvent(x: Float, y: Float, z: Float): SensorEvent {
            val ctor = SensorEvent::class.java.getDeclaredConstructor(Int::class.javaPrimitiveType).apply {
                isAccessible = true
            }
            return ctor.newInstance(3).apply {
                this.sensor = accelerometer
                this.values[0] = x
                this.values[1] = y
                this.values[2] = z
            }
        }

        val decoyBackupFile = File(context.cacheDir, "e2e-decoy-export.gbox")
        decoyBackupFile.delete()
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            // 1. Locked initially -> accelerometer must NOT be registered.
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertFalse(activity.isPanicSensorRegistered)

            // 2. Unlock primary mode, set Primary + Decoy PIN, and create a real secret note.
            activityViewModel.onAuthenticationSucceeded()
            assertTrue(activityViewModel.uiState.value.isPanicLockEnabled)
            assertTrue(activity.isPanicSensorRegistered)

            activityViewModel.setVaultPin("1234", "1234")
            activityViewModel.setDecoyPin("9876", "9876")
            assertTrue(activityViewModel.uiState.value.isDecoyPinConfigured)
            activityViewModel.saveNote(
                title = "Real Vault Note",
                content = "Top Secret Real Content",
                folderName = "PrimaryFolder"
            )
            assertEquals(1, activityViewModel.uiState.value.files.size)

            // 3. Launching SAF document picker unregisters panic sensor; result re-arms it.
            activity.launchOpenDocumentPicker()
            assertTrue(activity.isLaunchingDocumentPicker)
            assertFalse(activity.isPanicSensorRegistered)
            activity.onDocumentPickerResult(null)
            assertFalse(activity.isLaunchingDocumentPicker)
            assertTrue(activity.isPanicSensorRegistered)

            // 4. Face-down sensor transition locks vault (and initial face-down sample alone does not).
            activity.panicSensorListener.onSensorChanged(buildAccelEvent(0f, 0f, -9.8f))
            assertTrue("Initial face-down sample must not trigger instant lock", activityViewModel.uiState.value.isUnlocked)
            activity.panicSensorListener.onSensorChanged(buildAccelEvent(0f, 3.0f, 9.2f))
            assertTrue(activityViewModel.uiState.value.isUnlocked)
            activity.panicSensorListener.onSensorChanged(buildAccelEvent(0.2f, -0.3f, -9.5f))
            assertFalse("Upright -> face-down transition must panic-lock vault", activityViewModel.uiState.value.isUnlocked)
            assertFalse(activity.isPanicSensorRegistered)

            // 5. Unlock with Decoy PIN -> enters isolated decoy mode, real items absent, sensor active.
            activityViewModel.unlockWithPin("9876")
            assertTrue(activityViewModel.uiState.value.isUnlocked)
            assertTrue(activityViewModel.uiState.value.isDecoySession)
            assertTrue(activity.isPanicSensorRegistered)
            assertTrue(activityViewModel.uiState.value.files.isEmpty())
            assertTrue(activityViewModel.uiState.value.availableFolders.isEmpty())

            // Create decoy note & export decoy backup -> must NOT leak real vault items.
            activityViewModel.saveNote(title = "Decoy Note", content = "Harmless text", folderName = "Public")
            assertEquals(listOf("Decoy Note"), activityViewModel.uiState.value.files.map { it.originalName })

            activityViewModel.requestBackupExport("decoy-pass-1", "decoy-pass-1")
            activityViewModel.consumePendingBackupExportRequest()
            activity.onBackupExportPickerResult(Activity.RESULT_OK, Uri.fromFile(decoyBackupFile))
            assertTrue(decoyBackupFile.exists())

            // Verify exported .gbox backup contains ONLY Decoy Note when imported into a fresh vault check.
            val blobsBeforeCheck = vaultBlobsDir.list()?.toSet().orEmpty()
            val checkDb = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor(directExecutor)
                .setTransactionExecutor(directExecutor)
                .build()
            try {
                val freshRepo = VaultRepository(
                    context = context,
                    vaultDao = checkDb.vaultDao(),
                    cryptoEngine = cryptoEngine,
                    ioDispatcher = testDispatcher
                )
                val backupMgr = VaultBackupManager(freshRepo, ioDispatcher = testDispatcher)
                val imported = backupMgr.importBackup(
                    "decoy-pass-1".toCharArray(),
                    decoyBackupFile.inputStream()
                )
                assertEquals(1, imported.importedCount)
                assertEquals(
                    listOf("Decoy Note"),
                    freshRepo.getVaultFilesSnapshot(isDecoy = false).map { it.originalName }
                )
            } finally {
                checkDb.close()
                vaultBlobsDir.listFiles()
                    ?.filter { it.name !in blobsBeforeCheck }
                    ?.forEach { it.delete() }
            }

            // 6. Disabling panic lock unregisters accelerometer immediately and persists across restart.
            activityViewModel.setPanicLockEnabled(false)
            assertFalse(activityViewModel.uiState.value.isPanicLockEnabled)
            assertFalse(activity.isPanicSensorRegistered)
            activity.panicSensorListener.onSensorChanged(buildAccelEvent(0f, 3.0f, 9.2f))
            activity.panicSensorListener.onSensorChanged(buildAccelEvent(0f, 0f, -9.8f))
            assertTrue("Vault must remain unlocked when panic lock is disabled", activityViewModel.uiState.value.isUnlocked)

            controller.pause().stop().destroy()

            val controller2 = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            assertFalse(controller2.get().viewModel.uiState.value.isPanicLockEnabled)
            controller2.get().viewModel.onAuthenticationSucceeded()
            assertFalse(controller2.get().isPanicSensorRegistered)
            assertEquals(listOf("Real Vault Note"), controller2.get().viewModel.uiState.value.files.map { it.originalName })
            controller2.get().viewModel.setPanicLockEnabled(true)
            controller2.pause().stop().destroy()
        } finally {
            decoyBackupFile.delete()
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun screenProtectionFlagAndCalculatorDisguiseEndToEnd() = runTest(testDispatcher) {
        val launcherDisguiseManager = LauncherDisguiseManager(context)
        val pm = context.packageManager
        val mainComponent = ComponentName(context, MainActivity::class.java)
        val vaultAlias = ComponentName(context, "${context.packageName}${LauncherDisguiseManager.VAULT_LAUNCHER_ALIAS}")
        val calcAlias = ComponentName(context, "${context.packageName}${LauncherDisguiseManager.CALCULATOR_LAUNCHER_ALIAS}")

        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_calculator))
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_calculator_round))
        assertTrue(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_calculator) is AdaptiveIconDrawable)

        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher,
            launcherDisguiseManager = launcherDisguiseManager
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            // 1. FLAG_SECURE is active initially on startup.
            assertTrue(activityViewModel.uiState.value.isScreenProtectionEnabled)
            assertNotEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

            // 2. Locked mutations cannot disable FLAG_SECURE.
            activityViewModel.setScreenProtectionEnabled(false)
            assertTrue(activityViewModel.uiState.value.isScreenProtectionEnabled)
            assertNotEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

            // 3. Unlock Primary -> disable FLAG_SECURE live, then re-enable it live.
            activityViewModel.onAuthenticationSucceeded()
            activityViewModel.setScreenProtectionEnabled(false)
            assertFalse(activityViewModel.uiState.value.isScreenProtectionEnabled)
            assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

            activityViewModel.setScreenProtectionEnabled(true)
            assertTrue(activityViewModel.uiState.value.isScreenProtectionEnabled)
            assertNotEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

            // 4. Configure Primary & Decoy PINs, then activate Calculator Disguise.
            activityViewModel.setVaultPin("2468", "2468")
            activityViewModel.setDecoyPin("1357", "1357")
            activityViewModel.setCalculatorDisguiseEnabled(true)

            assertTrue(activityViewModel.uiState.value.isCalculatorDisguiseEnabled)
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(calcAlias))
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(vaultAlias))
            assertNotEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(mainComponent))

            // 5. Lock vault & restart MainActivity -> Calculator disguise stays active.
            activityViewModel.lockVault()
            controller.pause().stop().destroy()

            val controller2 = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity2 = controller2.get()
            val vm2 = activity2.viewModel
            assertTrue(vm2.uiState.value.isCalculatorDisguiseEnabled)
            assertFalse(vm2.uiState.value.isUnlocked)
            assertNotEquals(0, activity2.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

            // Invalid digit sequence returns false cleanly without leaking vault lock errors.
            var wrongUnlocked: Boolean? = null
            vm2.submitPin("9999") { wrongUnlocked = it }
            assertEquals(false, wrongUnlocked)
            assertFalse(vm2.uiState.value.isUnlocked)
            assertNull(vm2.uiState.value.errorMessage)

            // Decoy PIN unlocks into Decoy session; Decoy session cannot disable FLAG_SECURE or disguise.
            var decoyUnlocked: Boolean? = null
            vm2.submitPin("1357") { decoyUnlocked = it }
            assertEquals(true, decoyUnlocked)
            assertTrue(vm2.uiState.value.isUnlocked)
            assertTrue(vm2.uiState.value.isDecoySession)

            vm2.setScreenProtectionEnabled(false)
            assertTrue(vm2.uiState.value.isScreenProtectionEnabled)
            assertNotEquals(0, activity2.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
            vm2.setCalculatorDisguiseEnabled(false)
            assertTrue(vm2.uiState.value.isCalculatorDisguiseEnabled)

            // Lock and unlock Primary PIN via submitPin -> can restore standard launcher icon cleanly.
            vm2.lockVault()
            var primaryUnlocked: Boolean? = null
            vm2.submitPin("2468") { primaryUnlocked = it }
            assertEquals(true, primaryUnlocked)
            assertTrue(vm2.uiState.value.isUnlocked)
            assertFalse(vm2.uiState.value.isDecoySession)

            vm2.setCalculatorDisguiseEnabled(false)
            assertFalse(vm2.uiState.value.isCalculatorDisguiseEnabled)
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, pm.getComponentEnabledSetting(vaultAlias))
            assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, pm.getComponentEnabledSetting(calcAlias))

            controller2.pause().stop().destroy()
        } finally {
            launcherDisguiseManager.setCalculatorDisguiseEnabled(false)
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun zeroGalleryPrivateCameraPermissionGuardAndEndToEndFlow() = runTest(testDispatcher) {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        assertTrue(
            "AndroidManifest must declare CAMERA permission",
            packageInfo.requestedPermissions?.contains(Manifest.permission.CAMERA) == true
        )

        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel
            val app = activity.application

            activityViewModel.onAuthenticationSucceeded()
            assertTrue(activityViewModel.uiState.value.isUnlocked)

            // 1. Permission denied flow: permission prompt keeps vault unlocked across onStop().
            Shadows.shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
            activity.requestOpenPrivateCamera()
            val deniedReq = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull("RequestPermission launcher must start permission activity", deniedReq)
            assertTrue(activity.isLaunchingDocumentPicker)
            assertFalse(activityViewModel.uiState.value.showPrivateCamera)

            controller.pause().stop()
            assertTrue("Vault must remain unlocked during system camera permission dialog", activityViewModel.uiState.value.isUnlocked)

            controller.restart().start()
            val deniedResult = Intent().apply {
                putExtra(
                    "android.content.pm.extra.REQUEST_PERMISSIONS_NAMES",
                    arrayOf(Manifest.permission.CAMERA)
                )
                putExtra(
                    "android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS",
                    intArrayOf(PackageManager.PERMISSION_DENIED)
                )
            }
            Shadows.shadowOf(activity).receiveResult(deniedReq.intent, Activity.RESULT_OK, deniedResult)
            controller.resume()
            assertFalse(activity.isLaunchingDocumentPicker)
            assertFalse(activityViewModel.uiState.value.showPrivateCamera)
            assertNotNull(activityViewModel.uiState.value.errorMessage)

            // 2. Permission granted via dialog callback opens Private Camera without writing temp files.
            activity.requestOpenPrivateCamera()
            val grantedReq = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull("Second RequestPermission launch must dispatch cleanly", grantedReq)
            assertTrue(activity.isLaunchingDocumentPicker)
            controller.pause().stop()
            assertTrue(activityViewModel.uiState.value.isUnlocked)

            controller.restart().start()
            val grantedResult = Intent().apply {
                putExtra(
                    "android.content.pm.extra.REQUEST_PERMISSIONS_NAMES",
                    arrayOf(Manifest.permission.CAMERA)
                )
                putExtra(
                    "android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS",
                    intArrayOf(PackageManager.PERMISSION_GRANTED)
                )
            }
            Shadows.shadowOf(activity).receiveResult(grantedReq.intent, Activity.RESULT_OK, grantedResult)
            controller.resume()
            assertFalse(activity.isLaunchingDocumentPicker)
            assertTrue(activityViewModel.uiState.value.showPrivateCamera)

            // 3. Capturing a JPEG photo encrypts directly into vault_blobs, inherits folder, zeroes buffer.
            activityViewModel.createFolder("Receipts")
            activityViewModel.selectFolderFilter("Receipts")
            val jpegPayload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 5, 6, 7, 0xFF.toByte(), 0xD9.toByte())
            val mutableBuffer = jpegPayload.copyOf()
            activityViewModel.saveCapturedPrivatePhoto(mutableBuffer)

            assertFalse(activityViewModel.uiState.value.showPrivateCamera)
            assertTrue(mutableBuffer.all { it == 0.toByte() })
            val savedPhoto = activityViewModel.uiState.value.files.single()
            assertEquals("Receipts", savedPhoto.folderName)
            assertEquals("image/jpeg", savedPhoto.mimeType)
            assertTrue(Regex("""^Private_Photo_\d{8}_\d{6}\.jpg$""").matches(savedPhoto.originalName))
            assertArrayEquals(jpegPayload, repository.decryptDocumentBytes(savedPhoto.id))
            assertFalse(context.cacheDir.walkTopDown().any { it.isFile && it.extension.equals("jpg", ignoreCase = true) })

            // 4. When permission is already granted, requestOpenPrivateCamera opens immediately without picker guard,
            // and normal backgrounding dismisses the camera & locks the vault.
            Shadows.shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
            activity.requestOpenPrivateCamera()
            assertFalse(activity.isLaunchingDocumentPicker)
            assertTrue(activityViewModel.uiState.value.showPrivateCamera)

            controller.pause().stop()
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertFalse(activityViewModel.uiState.value.showPrivateCamera)

            controller.destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun breakInAuditLogAndIntruderSnapPermissionAndCaptureEndToEnd() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel
            val app = activity.application

            // Silent IntruderSnapCapturer degrades gracefully when CAMERA permission is missing.
            Shadows.shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
            var silentResult: ByteArray? = byteArrayOf(1)
            IntruderSnapCapturer(activity).captureSilentFrontSnap(activity) { silentResult = it }
            assertNull(silentResult)

            activityViewModel.onAuthenticationSucceeded()
            activityViewModel.setVaultPin("2468", "2468")
            activityViewModel.setDecoyPin("9876", "9876")

            // 1. Enabling Intruder Selfie without permission guards vault across onStop() and stays off if denied.
            activity.requestEnableIntruderSnap(true)
            val deniedReq = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull(deniedReq)
            assertTrue(activity.isLaunchingDocumentPicker)
            controller.pause().stop()
            assertTrue("Vault must stay unlocked during CAMERA permission dialog", activityViewModel.uiState.value.isUnlocked)

            controller.restart().start()
            Shadows.shadowOf(activity).receiveResult(
                deniedReq.intent,
                Activity.RESULT_OK,
                Intent().apply {
                    putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES", arrayOf(Manifest.permission.CAMERA))
                    putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS", intArrayOf(PackageManager.PERMISSION_DENIED))
                }
            )
            controller.resume()
            assertFalse(activity.isLaunchingDocumentPicker)
            assertFalse(activityViewModel.uiState.value.isIntruderSnapEnabled)
            assertNotNull(activityViewModel.uiState.value.errorMessage)

            // 2. Permission grant turns Intruder Selfie on.
            activity.requestEnableIntruderSnap(true)
            val grantedReq = Shadows.shadowOf(activity).nextStartedActivityForResult
            assertNotNull(grantedReq)
            controller.pause().stop()
            controller.restart().start()
            Shadows.shadowOf(activity).receiveResult(
                grantedReq.intent,
                Activity.RESULT_OK,
                Intent().apply {
                    putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_NAMES", arrayOf(Manifest.permission.CAMERA))
                    putExtra("android.content.pm.extra.REQUEST_PERMISSIONS_RESULTS", intArrayOf(PackageManager.PERMISSION_GRANTED))
                }
            )
            controller.resume()
            assertTrue(activityViewModel.uiState.value.isIntruderSnapEnabled)

            // 3. 3 failed PIN attempts queue & safely consume Intruder capture without crashing lock UI.
            activityViewModel.lockVault()
            activityViewModel.unlockWithPin("0001")
            activityViewModel.unlockWithPin("0002")
            activityViewModel.unlockWithPin("0003")
            val log3Id = activityViewModel.uiState.value.pendingIntruderCaptureLogId
            assertNotNull(log3Id)

            val snapBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 4, 5, 6, 0xFF.toByte(), 0xD9.toByte())
            activityViewModel.onIntruderPhotoCaptured(log3Id!!, snapBytes.copyOf())
            assertNull(activityViewModel.uiState.value.pendingIntruderCaptureLogId)

            // 4. Decoy session isolates logs and primary snapshots.
            activityViewModel.unlockWithPin("9876")
            assertTrue(activityViewModel.uiState.value.isDecoySession)
            assertTrue(activityViewModel.uiState.value.breakInLogs.isEmpty())
            assertTrue(activityViewModel.uiState.value.files.isEmpty())

            // 5. Primary unlock exposes break-in logs, opens View Snap in viewer, and clears logs cleanly.
            activityViewModel.lockVault()
            activityViewModel.unlockWithPin("2468")
            assertFalse(activityViewModel.uiState.value.isDecoySession)
            assertEquals(3, activityViewModel.uiState.value.breakInLogs.size)
            val snapFileId = activityViewModel.uiState.value.breakInLogs.first { it.id == log3Id }.vaultFileId
            assertNotNull(snapFileId)

            activityViewModel.openBreakInSnap(snapFileId!!)
            assertTrue(activityViewModel.uiState.value.activeViewerContent is VaultViewerContent.ImageContent)
            activityViewModel.closeDocumentViewer()

            activityViewModel.clearBreakInLogs()
            assertTrue(activityViewModel.uiState.value.breakInLogs.isEmpty())
            assertFalse("Intruder snap encrypted file must remain in primary vault after clearing logs", activityViewModel.uiState.value.files.isEmpty())
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
            assertTrue(viewerEphemeralDir.listFiles()?.isEmpty() ?: true)

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun localUserProfileRecycleBinIntruderSnapsAndInstantViewerEndToEnd() = runTest(testDispatcher) {
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            // 1. Unlock requests Local User Profile dialog cleanly.
            activityViewModel.onAuthenticationSucceeded(openPinSettings = true)
            assertTrue(activityViewModel.uiState.value.openPinSettingsRequested)
            activityViewModel.consumeOpenPinSettingsRequest()
            assertFalse(activityViewModel.uiState.value.openPinSettingsRequested)

            activityViewModel.setVaultPin("2468", "2468")
            activityViewModel.setDecoyPin("1357", "1357")
            activityViewModel.setIntruderSnapEnabled(true)

            // 2. Toggle FLAG_SECURE live from Local User Profile settings.
            activityViewModel.setScreenProtectionEnabled(false)
            assertFalse(activityViewModel.uiState.value.isScreenProtectionEnabled)
            assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
            activityViewModel.setScreenProtectionEnabled(true)
            assertNotEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)

            // 3. Import document, soft-delete to 30-day Recycle Bin, restore, and permanently delete.
            val docUri = registerSafDocument("profile-1", "Secret_Contract.txt", "text/plain", "Contract terms".toByteArray())
            activityViewModel.importDocument(docUri)
            val doc = activityViewModel.uiState.value.files.single()

            activityViewModel.deleteDocument(doc.id)
            assertTrue(activityViewModel.uiState.value.files.isEmpty())
            val trashed = activityViewModel.uiState.value.trashedFiles.single()
            assertEquals(doc.id, trashed.id)
            assertEquals(30, VaultRepository.remainingTrashDays(trashed.deletedAt!!))
            assertTrue(File(vaultBlobsDir, doc.encryptedFileName).exists())

            activityViewModel.restoreTrashedFile(doc.id)
            assertTrue(activityViewModel.uiState.value.trashedFiles.isEmpty())
            assertEquals(listOf(doc.id), activityViewModel.uiState.value.files.map { it.id })

            activityViewModel.deleteDocument(doc.id)
            activityViewModel.permanentlyDeleteTrashedFile(doc.id)
            assertTrue(activityViewModel.uiState.value.trashedFiles.isEmpty())
            assertFalse(File(vaultBlobsDir, doc.encryptedFileName).exists())

            // 4. 3 wrong PINs attach intruder snapshot into dedicated "Intruder Snaps" folder & open cleanly.
            activityViewModel.lockVault()
            activityViewModel.unlockWithPin("9001")
            activityViewModel.unlockWithPin("9002")
            activityViewModel.unlockWithPin("9003")
            val log3Id = activityViewModel.uiState.value.pendingIntruderCaptureLogId!!
            val snapPayload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 9, 8, 7, 0xFF.toByte(), 0xD9.toByte())
            activityViewModel.onIntruderPhotoCaptured(log3Id, snapPayload.copyOf())

            // Decoy mode cannot view primary break-in logs or primary "Intruder Snaps".
            activityViewModel.unlockWithPin("1357")
            assertTrue(activityViewModel.uiState.value.isDecoySession)
            assertTrue(activityViewModel.uiState.value.breakInLogs.isEmpty())
            assertTrue(activityViewModel.uiState.value.files.isEmpty())
            activityViewModel.lockVault()

            // Primary unlock filters media chips & "Intruder Snaps" folder cleanly without leaking virtual tokens.
            activityViewModel.unlockWithPin("2468")
            assertFalse(activityViewModel.uiState.value.isDecoySession)
            assertTrue(VaultRepository.INTRUDER_SNAPS_FOLDER in activityViewModel.uiState.value.availableFolders)

            val videoUri = registerSafDocument("profile-vid", "Brief.mp4", "video/mp4", byteArrayOf(1, 2, 3))
            val audioUri = registerSafDocument("profile-aud", "Memo.mp3", "audio/mpeg", byteArrayOf(4, 5, 6))
            val pdfUri = registerSafDocument("profile-pdf", "Deed.pdf", "application/pdf", "%PDF-1.7".toByteArray())
            activityViewModel.importDocument(videoUri)
            activityViewModel.importDocument(audioUri)
            activityViewModel.importDocument(pdfUri)
            activityViewModel.saveNote("Profile Note", "Secret body")

            activityViewModel.selectFolderFilter(VaultUiState.IMAGES_FILTER_TOKEN)
            assertEquals(1, activityViewModel.uiState.value.filteredFiles.size)
            assertEquals(VaultRepository.INTRUDER_SNAPS_FOLDER, activityViewModel.uiState.value.filteredFiles.single().folderName)

            val extraDocUri = registerSafDocument("profile-extra", "Receipt.pdf", "application/pdf", "%PDF-rcpt".toByteArray())
            activityViewModel.importDocument(extraDocUri)
            val importedExtra = activityViewModel.uiState.value.files.first { it.originalName == "Receipt.pdf" }
            assertNull("Virtual filter token must not be written into Room", importedExtra.folderName)

            activityViewModel.selectFolderFilter(VaultUiState.VIDEOS_FILTER_TOKEN)
            assertEquals(listOf("Brief.mp4"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })
            activityViewModel.selectFolderFilter(VaultUiState.AUDIO_FILTER_TOKEN)
            assertEquals(listOf("Memo.mp3"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })
            activityViewModel.selectFolderFilter(VaultUiState.DOCUMENTS_FILTER_TOKEN)
            assertEquals(
                setOf("Deed.pdf", "Receipt.pdf"),
                activityViewModel.uiState.value.filteredFiles.map { it.originalName }.toSet()
            )
            activityViewModel.selectFolderFilter(VaultUiState.NOTES_FILTER_TOKEN)
            assertEquals(listOf("Profile Note"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })

            activityViewModel.selectFolderFilter(VaultRepository.INTRUDER_SNAPS_FOLDER)
            val snapEntity = activityViewModel.uiState.value.filteredFiles.single()
            assertEquals(VaultRepository.INTRUDER_SNAPS_FOLDER, snapEntity.folderName)

            activityViewModel.openBreakInSnap(snapEntity.id)
            assertFalse(activityViewModel.uiState.value.isLoadingPreview)
            assertTrue(activityViewModel.uiState.value.activeViewerContent is VaultViewerContent.ImageContent)
            activityViewModel.closeDocumentViewer()
            assertNull(activityViewModel.uiState.value.activeViewerContent)

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    @Test
    fun homeGridAndListViewSwitcherRendersThumbnailsAndOpensDocumentEndToEnd() = runTest(testDispatcher) {
        val pdfStubBitmap = Bitmap.createBitmap(48, 72, Bitmap.Config.ARGB_8888)
        MainActivity.viewModelFactoryOverride = VaultViewModel.provideFactory(
            repository = repository,
            biometricAuthManager = BiometricAuthManager(),
            pinSecurityManager = pinSecurityManager,
            ioDispatcher = testDispatcher,
            pdfThumbnailRenderer = { _, pdfBytes, _ ->
                if (pdfBytes.decodeToString().startsWith("%PDF-")) pdfStubBitmap else null
            }
        )
        try {
            val controller = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
            val activity = controller.get()
            val activityViewModel = activity.viewModel

            activityViewModel.onAuthenticationSucceeded()
            assertFalse(activityViewModel.uiState.value.isGridView)

            val sourceBitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val pngBytes = ByteArrayOutputStream().use { out ->
                sourceBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
            sourceBitmap.recycle()

            val imageUri = registerSafDocument("grid-img", "Vault_Card.png", "image/png", pngBytes)
            val pdfUri = registerSafDocument("grid-pdf", "Deed_Scan.pdf", "application/pdf", "%PDF-1.7".toByteArray())
            activityViewModel.createFolder("Personal")
            activityViewModel.importDocument(imageUri)
            activityViewModel.importDocument(pdfUri)
            activityViewModel.saveNote("Grid Memo", "Hardware-backed note preview")

            val imageDoc = activityViewModel.uiState.value.files.first { it.originalName == "Vault_Card.png" }
            val pdfDoc = activityViewModel.uiState.value.files.first { it.originalName == "Deed_Scan.pdf" }
            val noteDoc = activityViewModel.uiState.value.files.first { it.isNote }

            // On All tab: symmetric Category & Folder overview in both List and Grid view.
            assertTrue(activityViewModel.uiState.value.isShowingCategoryOverview)
            val overviewMap = activityViewModel.uiState.value.categoryOverviews.associate { it.token to it.itemCount }
            assertEquals(1, overviewMap[VaultUiState.IMAGES_FILTER_TOKEN])
            assertEquals(0, overviewMap[VaultUiState.VIDEOS_FILTER_TOKEN])
            assertEquals(0, overviewMap[VaultUiState.AUDIO_FILTER_TOKEN])
            assertEquals(1, overviewMap[VaultUiState.DOCUMENTS_FILTER_TOKEN])
            assertEquals(1, overviewMap[VaultUiState.NOTES_FILTER_TOKEN])
            assertEquals(listOf(VaultFolderOverview("Personal", 0)), activityViewModel.uiState.value.folderOverviews)

            // Search on All exits overview cleanly to show matching encrypted files.
            activityViewModel.updateSearchQuery("Deed")
            assertFalse(activityViewModel.uiState.value.isShowingCategoryOverview)
            assertEquals(listOf("Deed_Scan.pdf"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })
            activityViewModel.updateSearchQuery("")
            assertTrue(activityViewModel.uiState.value.isShowingCategoryOverview)

            // Switch to 2-Column Grid View -> persists and drills into Images, Documents, Notes.
            activityViewModel.toggleViewMode()
            assertTrue(activityViewModel.uiState.value.isGridView)
            assertTrue(repository.isGridViewEnabled())

            activityViewModel.selectFolderFilter(VaultUiState.IMAGES_FILTER_TOKEN)
            assertFalse(activityViewModel.uiState.value.isShowingCategoryOverview)
            assertEquals(listOf("Vault_Card.png"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })
            activityViewModel.requestGridThumbnail(imageDoc)
            assertNotNull(activityViewModel.uiState.value.gridThumbnails[imageDoc.id])

            activityViewModel.selectFolderFilter(VaultUiState.DOCUMENTS_FILTER_TOKEN)
            assertEquals(listOf("Deed_Scan.pdf"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })
            activityViewModel.requestGridThumbnail(pdfDoc)
            assertEquals(pdfStubBitmap, activityViewModel.uiState.value.gridThumbnails[pdfDoc.id])

            activityViewModel.selectFolderFilter(VaultUiState.NOTES_FILTER_TOKEN)
            assertEquals(listOf("Grid Memo"), activityViewModel.uiState.value.filteredFiles.map { it.originalName })
            activityViewModel.requestGridThumbnail(noteDoc)
            assertEquals("Hardware-backed note preview", activityViewModel.uiState.value.gridNotePreviews[noteDoc.id])
            assertTrue(viewerEphemeralDir.listFiles().isNullOrEmpty())

            // Return to All overview cleanly.
            activityViewModel.selectFolderFilter(null)
            assertTrue(activityViewModel.uiState.value.isShowingCategoryOverview)

            // Drill into Images and open document via zero-leak in-app viewer.
            activityViewModel.selectFolderFilter(VaultUiState.IMAGES_FILTER_TOKEN)
            activityViewModel.requestOpenDocument(imageDoc.id)
            assertTrue(activityViewModel.uiState.value.activeViewerContent is VaultViewerContent.ImageContent)
            activityViewModel.closeDocumentViewer()
            assertNull(activityViewModel.uiState.value.activeViewerContent)

            // Switch back to List View -> preference persists and thumbnail caches clear.
            activityViewModel.toggleViewMode()
            assertFalse(activityViewModel.uiState.value.isGridView)
            assertFalse(repository.isGridViewEnabled())
            assertTrue(activityViewModel.uiState.value.gridThumbnails.isEmpty())
            assertTrue(activityViewModel.uiState.value.gridNotePreviews.isEmpty())

            // Re-enable Grid View and lock -> grid thumbnails & previews are wiped cleanly.
            activityViewModel.setGridView(true)
            activityViewModel.requestGridThumbnail(imageDoc)
            assertFalse(activityViewModel.uiState.value.gridThumbnails.isEmpty())
            activityViewModel.lockVault()
            assertFalse(activityViewModel.uiState.value.isUnlocked)
            assertTrue(activityViewModel.uiState.value.gridThumbnails.isEmpty())
            assertTrue(activityViewModel.uiState.value.gridNotePreviews.isEmpty())

            controller.pause().stop().destroy()
        } finally {
            MainActivity.viewModelFactoryOverride = null
        }
    }

    class E2eDocumentProvider : ContentProvider() {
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
            const val AUTHORITY = "com.cactus.goponbox.e2edocs"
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

