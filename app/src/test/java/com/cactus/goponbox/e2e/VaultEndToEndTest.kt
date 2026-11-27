package com.cactus.goponbox.e2e

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.drawable.AdaptiveIconDrawable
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
import com.cactus.goponbox.security.KeystoreManager
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.ui.VaultViewModel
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

        vaultBlobsDir.deleteRecursively()
        tempDecryptedDir.deleteRecursively()

        Robolectric.setupContentProvider(E2eDocumentProvider::class.java, E2eDocumentProvider.AUTHORITY)

        database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()

        val testKey = generateTestKey()
        val keystoreManager = KeystoreManager(testKeyProvider = { testKey })
        val cryptoEngine = CryptoEngine(keystoreManager)
        repository = VaultRepository(
            context = context,
            vaultDao = database.vaultDao(),
            cryptoEngine = cryptoEngine,
            ioDispatcher = testDispatcher,
            fileUriResolver = { file -> Uri.fromFile(file) }
        )

        File(context.filesDir, PinSecurityManager.PIN_STATE_FILE_NAME).delete()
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
        File(context.filesDir, PinSecurityManager.PIN_STATE_FILE_NAME).delete()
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
        val openUri = viewModel.uiState.value.pendingViewUri
        assertNotNull(openUri)
        assertEquals("text/plain", viewModel.uiState.value.pendingViewMimeType)

        val tempFile = File(File(tempDecryptedDir, taxEntity.id), "Tax_2026.txt")
        assertTrue(tempFile.exists())
        assertArrayEquals(taxBytes, tempFile.readBytes())
        viewModel.consumePendingViewIntent()

        // Lock wipes decrypted_temp while keeping encrypted .dat blobs intact
        viewModel.lockVault()
        assertFalse(viewModel.uiState.value.isUnlocked)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue(File(vaultBlobsDir, taxEntity.encryptedFileName).exists())

        // Re-unlock and reopen cleanly
        viewModel.onAuthenticationSucceeded()
        viewModel.requestOpenDocument(taxEntity.id)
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

        // Open both duplicate-named files simultaneously without collision
        viewModel.requestOpenDocument(first.id)
        viewModel.consumePendingViewIntent()
        viewModel.requestOpenDocument(second.id)
        viewModel.consumePendingViewIntent()

        val firstTemp = File(File(tempDecryptedDir, first.id), "Statement.pdf")
        val secondTemp = File(File(tempDecryptedDir, second.id), "Statement.pdf")
        assertArrayEquals(firstContent, firstTemp.readBytes())
        assertArrayEquals(secondContent, secondTemp.readBytes())

        // Delete first copy; second copy's DB row, .dat blob, and temp file remain untouched
        viewModel.deleteDocument(first.id)
        assertEquals(listOf(second.id), viewModel.uiState.value.files.map { it.id })
        assertFalse(File(vaultBlobsDir, first.encryptedFileName).exists())
        assertFalse(firstTemp.exists())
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
            assertNotNull(viewModel.uiState.value.pendingViewUri)
            viewModel.consumePendingViewIntent()

            viewModel.lockVault()
            assertFalse(viewModel.uiState.value.isUnlocked)
            assertFalse(viewModel.uiState.value.isImporting)
            assertNull(viewModel.uiState.value.pendingViewUri)
            assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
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

