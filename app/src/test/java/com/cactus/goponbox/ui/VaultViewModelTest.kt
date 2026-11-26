package com.cactus.goponbox.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.CryptoEngine
import com.cactus.goponbox.security.KeystoreManager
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
    private lateinit var viewModelStore: ViewModelStore
    private lateinit var viewModel: VaultViewModel
    private lateinit var vaultBlobsDir: File
    private lateinit var tempDecryptedDir: File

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

        Robolectric.setupContentProvider(TestDocumentProvider::class.java, TestDocumentProvider.AUTHORITY)

        database = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()

        val testKey = generateTestKey()
        val cryptoEngine = CryptoEngine(KeystoreManager(testKeyProvider = { testKey }))
        repository = VaultRepository(
            context = context,
            vaultDao = database.vaultDao(),
            cryptoEngine = cryptoEngine,
            ioDispatcher = testDispatcher,
            fileUriResolver = { file -> Uri.fromFile(file) }
        )

        viewModelStore = ViewModelStore()
        viewModel = ViewModelProvider(
            viewModelStore,
            VaultViewModel.provideFactory(repository)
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
        val uri = registerSafDocument(
            fileName = "Contract.pdf",
            mimeType = "application/pdf",
            content = "Signed contract bytes".toByteArray()
        )
        viewModel.importDocument(uri)
        assertNull(viewModel.uiState.value.errorMessage)

        val storedFile = viewModel.uiState.value.files.single()
        viewModel.requestOpenDocument(storedFile.id)

        assertNotNull(viewModel.uiState.value.pendingViewUri)
        assertEquals("application/pdf", viewModel.uiState.value.pendingViewMimeType)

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
        assertNull(viewModel.uiState.value.pendingViewUri)
        assertNotNull(viewModel.uiState.value.errorMessage)
        assertTrue(tempDecryptedDir.listFiles()?.isEmpty() ?: true)
    }

    @Test
    fun lockVaultWipesDecryptedTempFilesAndResetsLockState() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val uri = registerSafDocument("Medical_Report.pdf", "application/pdf", "Confidential".toByteArray())
        viewModel.importDocument(uri)
        assertNull(viewModel.uiState.value.errorMessage)

        val stored = viewModel.uiState.value.files.single()
        viewModel.requestOpenDocument(stored.id)

        assertNotNull(viewModel.uiState.value.pendingViewUri)
        assertTrue(File(File(tempDecryptedDir, stored.id), "Medical_Report.pdf").exists())
        assertTrue(File(vaultBlobsDir, stored.encryptedFileName).exists())

        viewModel.lockVault()

        assertFalse(viewModel.uiState.value.isUnlocked)
        assertNull(viewModel.uiState.value.pendingViewUri)
        assertNull(viewModel.uiState.value.pendingViewMimeType)
        assertTrue("decrypted_temp must be wiped on lock", tempDecryptedDir.listFiles()?.isEmpty() ?: true)
        assertTrue("Encrypted .dat blob must stay intact", File(vaultBlobsDir, stored.encryptedFileName).exists())
    }

    @Test
    fun deleteDocumentRemovesItemFromUiState() = runTest(testDispatcher) {
        viewModel.onAuthenticationSucceeded()
        val uri = registerSafDocument("Temporary_Note.txt", "text/plain", "Note body".toByteArray())
        viewModel.importDocument(uri)
        assertNull(viewModel.uiState.value.errorMessage)

        val stored = viewModel.uiState.value.files.single()
        viewModel.deleteDocument(stored.id)

        assertTrue(viewModel.uiState.value.files.isEmpty())
        assertFalse(File(vaultBlobsDir, stored.encryptedFileName).exists())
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
