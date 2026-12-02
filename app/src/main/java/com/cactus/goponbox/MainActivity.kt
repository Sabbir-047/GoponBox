package com.cactus.goponbox

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.ui.GoponBoxTheme
import com.cactus.goponbox.ui.VaultRootScreen
import com.cactus.goponbox.ui.VaultViewModel

/**
 * Primary entry activity for গোপনবক্স (GoponBox).
 *
 * Extends [FragmentActivity] for AndroidX BiometricPrompt compatibility, registers SAF import,
 * SAF restore export, and MediaStore delete-request launchers before `onStart()`, enforces
 * [WindowManager.LayoutParams.FLAG_SECURE], preserves unlock state across system picker/dialog
 * handoffs, and locks + wipes `decrypted_temp` on normal backgrounding.
 */
class MainActivity : FragmentActivity() {

    internal var isLaunchingDocumentPicker: Boolean = false
        private set

    internal var isLaunchingExternalViewer: Boolean = false
        private set

    internal var isLaunchingSystemDialog: Boolean = false
        private set

    private var pendingRestoreDocumentId: String? = null
    private var pendingMediaDeleteFileName: String? = null

    private val vaultRepository: VaultRepository by lazy {
        val database = VaultDatabase.getInstance(applicationContext)
        VaultRepository(
            context = applicationContext,
            vaultDao = database.vaultDao()
        )
    }

    private val pinSecurityManager: PinSecurityManager by lazy {
        PinSecurityManager(applicationContext)
    }

    internal val viewModel: VaultViewModel by viewModels {
        viewModelFactoryOverride ?: VaultViewModel.provideFactory(
            repository = vaultRepository,
            pinSecurityManager = pinSecurityManager
        )
    }

    private val openDocumentLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { selectedUri ->
            onDocumentPickerResult(selectedUri)
        }

    private val createDocumentLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            onRestorePickerResult(result.resultCode, result.data?.data)
        }

    private val mediaDeleteLauncher: ActivityResultLauncher<IntentSenderRequest> =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            onMediaDeleteDialogResult(result.resultCode)
        }

    private val backupExportLauncher: ActivityResultLauncher<Intent> =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            onBackupExportPickerResult(result.resultCode, result.data?.data)
        }

    private val backupImportLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { selectedUri ->
            onBackupImportPickerResult(selectedUri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            isLaunchingDocumentPicker = savedInstanceState.getBoolean(KEY_LAUNCHING_PICKER, false)
            isLaunchingExternalViewer = savedInstanceState.getBoolean(KEY_LAUNCHING_VIEWER, false)
            isLaunchingSystemDialog = savedInstanceState.getBoolean(KEY_LAUNCHING_SYSTEM_DIALOG, false)
            pendingRestoreDocumentId = savedInstanceState.getString(KEY_PENDING_RESTORE_ID)
            pendingMediaDeleteFileName = savedInstanceState.getString(KEY_PENDING_MEDIA_DELETE_NAME)
        }

        // Harden SurfaceFlinger window buffer against screenshots and recents previews.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        setContent {
            GoponBoxTheme {
                val uiState by viewModel.uiState.collectAsState()

                LaunchedEffect(uiState.pendingViewUri) {
                    val uri = uiState.pendingViewUri ?: return@LaunchedEffect
                    val mimeType = uiState.pendingViewMimeType ?: "*/*"
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        isLaunchingExternalViewer = true
                        startActivity(viewIntent)
                    } catch (_: ActivityNotFoundException) {
                        isLaunchingExternalViewer = false
                        viewModel.reportError(
                            "No installed app can open documents of type $mimeType."
                        )
                    } catch (t: Throwable) {
                        isLaunchingExternalViewer = false
                        viewModel.reportError(
                            t.message ?: "Unable to open decrypted document."
                        )
                    } finally {
                        viewModel.consumePendingViewIntent()
                    }
                }

                LaunchedEffect(uiState.pendingMediaDeleteUri) {
                    val sourceUri = uiState.pendingMediaDeleteUri ?: return@LaunchedEffect
                    val docName = uiState.pendingMediaDeleteName
                    viewModel.consumePendingMediaDelete()
                    launchMediaDeletePrompt(sourceUri, docName)
                }

                LaunchedEffect(uiState.pendingRestoreDocument) {
                    val doc = uiState.pendingRestoreDocument ?: return@LaunchedEffect
                    viewModel.consumePendingRestoreRequest()
                    launchRestoreDocumentPicker(doc)
                }

                LaunchedEffect(uiState.pendingBackupExportFileName) {
                    val fileName = uiState.pendingBackupExportFileName ?: return@LaunchedEffect
                    viewModel.consumePendingBackupExportRequest()
                    launchBackupExportPicker(fileName)
                }

                LaunchedEffect(uiState.pendingBackupImportPicker) {
                    if (!uiState.pendingBackupImportPicker) return@LaunchedEffect
                    viewModel.consumePendingBackupImportPicker()
                    launchBackupImportPicker()
                }

                VaultRootScreen(
                    uiState = uiState,
                    onUnlockClick = { viewModel.authenticate(this@MainActivity) },
                    onSetPinFromLockClick = {
                        viewModel.authenticate(
                            activity = this@MainActivity,
                            openPinSettingsOnSuccess = true
                        )
                    },
                    onTogglePinEntry = viewModel::togglePinEntryMode,
                    onPinDigit = viewModel::onPinDigitEntered,
                    onPinBackspace = viewModel::onPinBackspace,
                    onPinClear = viewModel::clearEnteredPin,
                    onPinSubmit = viewModel::submitEnteredPin,
                    onSetVaultPin = viewModel::setVaultPin,
                    onRemoveVaultPin = viewModel::removeVaultPin,
                    onConsumePinSettingsRequest = viewModel::consumeOpenPinSettingsRequest,
                    onRequestBackupExport = viewModel::requestBackupExport,
                    onRequestBackupImportPicker = viewModel::requestBackupImportPicker,
                    onConfirmBackupImport = viewModel::confirmBackupImport,
                    onCancelBackupImport = viewModel::cancelBackupImport,
                    onLockClick = { viewModel.lockVault() },
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSelectFolder = viewModel::selectFolderFilter,
                    onCreateFolder = viewModel::createFolder,
                    onUpdateItemFolder = viewModel::updateItemFolder,
                    onNewNoteClick = { viewModel.openNewNoteEditor() },
                    onEditNoteFromViewer = viewModel::openEditNoteEditor,
                    onSaveNote = { title, content, folder ->
                        viewModel.saveNote(title, content, folder)
                    },
                    onDismissNoteEditor = viewModel::closeNoteEditor,
                    onImportClick = { launchOpenDocumentPicker() },
                    onOpenDocument = viewModel::requestOpenDocument,
                    onCloseViewer = viewModel::closeDocumentViewer,
                    onOpenDocumentExternally = viewModel::openDocumentExternally,
                    onRestoreDocument = viewModel::requestRestoreDocument,
                    onDeleteDocument = viewModel::deleteDocument,
                    onClearMessages = viewModel::clearMessages
                )
            }
        }
    }

    internal fun launchOpenDocumentPicker() {
        launchDocumentPickerSafely {
            openDocumentLauncher.launch(arrayOf("*/*"))
        }
    }

    internal fun launchDocumentPickerSafely(launchAction: () -> Unit) {
        try {
            isLaunchingDocumentPicker = true
            launchAction()
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            viewModel.reportError(
                t.message ?: "Unable to launch system document picker."
            )
        }
    }

    internal fun onDocumentPickerResult(selectedUri: Uri?) {
        isLaunchingDocumentPicker = false
        if (selectedUri != null) {
            viewModel.importDocument(selectedUri)
        }
    }

    internal fun launchRestoreDocumentPicker(document: VaultFileEntity) {
        pendingRestoreDocumentId = document.id
        val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = document.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_TITLE, document.originalName)
        }
        try {
            isLaunchingDocumentPicker = true
            createDocumentLauncher.launch(createIntent)
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            pendingRestoreDocumentId = null
            viewModel.reportError(
                t.message ?: "Unable to launch destination picker for restore."
            )
        }
    }

    internal fun onRestorePickerResult(resultCode: Int, destinationUri: Uri?) {
        isLaunchingDocumentPicker = false
        val documentId = pendingRestoreDocumentId
        pendingRestoreDocumentId = null
        if (resultCode == Activity.RESULT_OK && destinationUri != null && documentId != null) {
            viewModel.restoreDocumentToUri(documentId, destinationUri)
        }
    }

    internal fun launchBackupExportPicker(fileName: String) {
        val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, fileName)
        }
        try {
            isLaunchingDocumentPicker = true
            backupExportLauncher.launch(createIntent)
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            viewModel.cancelBackupExport()
            viewModel.reportError(
                t.message ?: "Unable to launch destination picker for encrypted backup."
            )
        }
    }

    internal fun onBackupExportPickerResult(resultCode: Int, destinationUri: Uri?) {
        isLaunchingDocumentPicker = false
        if (resultCode == Activity.RESULT_OK && destinationUri != null) {
            viewModel.completeBackupExport(destinationUri)
        } else {
            viewModel.cancelBackupExport()
        }
    }

    internal fun launchBackupImportPicker() {
        launchDocumentPickerSafely {
            backupImportLauncher.launch(arrayOf("*/*"))
        }
    }

    internal fun onBackupImportPickerResult(selectedUri: Uri?) {
        isLaunchingDocumentPicker = false
        viewModel.onBackupImportUriSelected(selectedUri)
    }

    internal fun launchMediaDeletePrompt(sourceUri: Uri, documentName: String?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            viewModel.onMediaDeleteResult(deleted = false, documentName = documentName)
            return
        }

        val mediaUri = vaultRepository.resolveMediaStoreUri(sourceUri)
        if (mediaUri == null) {
            viewModel.onMediaDeleteResult(deleted = false, documentName = documentName)
            return
        }

        val deleteIntentSender = runCatching {
            MediaStore.createDeleteRequest(contentResolver, listOf(mediaUri)).intentSender
        }.getOrNull()

        if (deleteIntentSender == null) {
            viewModel.onMediaDeleteResult(deleted = false, documentName = documentName)
            return
        }

        try {
            pendingMediaDeleteFileName = documentName
            isLaunchingSystemDialog = true
            mediaDeleteLauncher.launch(IntentSenderRequest.Builder(deleteIntentSender).build())
        } catch (_: Throwable) {
            isLaunchingSystemDialog = false
            pendingMediaDeleteFileName = null
            viewModel.onMediaDeleteResult(deleted = false, documentName = documentName)
        }
    }

    internal fun onMediaDeleteDialogResult(resultCode: Int) {
        isLaunchingSystemDialog = false
        val name = pendingMediaDeleteFileName
        pendingMediaDeleteFileName = null
        viewModel.onMediaDeleteResult(
            deleted = resultCode == Activity.RESULT_OK,
            documentName = name
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LAUNCHING_PICKER, isLaunchingDocumentPicker)
        outState.putBoolean(KEY_LAUNCHING_VIEWER, isLaunchingExternalViewer)
        outState.putBoolean(KEY_LAUNCHING_SYSTEM_DIALOG, isLaunchingSystemDialog)
        outState.putString(KEY_PENDING_RESTORE_ID, pendingRestoreDocumentId)
        outState.putString(KEY_PENDING_MEDIA_DELETE_NAME, pendingMediaDeleteFileName)
    }

    override fun onResume() {
        super.onResume()
        // ActivityResult callbacks execute before onResume(); clear transient guards defensively.
        isLaunchingDocumentPicker = false
        isLaunchingExternalViewer = false
        isLaunchingSystemDialog = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            when {
                isLaunchingDocumentPicker -> Unit
                isLaunchingSystemDialog -> Unit
                isLaunchingExternalViewer -> {
                    isLaunchingExternalViewer = false
                }
                else -> viewModel.lockVault()
            }
        }
    }

    internal companion object {
        private const val KEY_LAUNCHING_PICKER = "state_launching_picker"
        private const val KEY_LAUNCHING_VIEWER = "state_launching_viewer"
        private const val KEY_LAUNCHING_SYSTEM_DIALOG = "state_launching_system_dialog"
        private const val KEY_PENDING_RESTORE_ID = "state_pending_restore_id"
        private const val KEY_PENDING_MEDIA_DELETE_NAME = "state_pending_media_delete_name"

        internal var viewModelFactoryOverride: ViewModelProvider.Factory? = null
    }
}
