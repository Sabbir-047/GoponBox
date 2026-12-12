package com.cactus.goponbox

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.FaceDownPanicEvaluator
import com.cactus.goponbox.security.IntruderSnapCapturer
import com.cactus.goponbox.security.LauncherDisguiseManager
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.ui.GoponBoxTheme
import com.cactus.goponbox.ui.VaultRootScreen
import com.cactus.goponbox.ui.VaultUiState
import com.cactus.goponbox.ui.VaultViewModel
import kotlinx.coroutines.launch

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

    internal var isPanicSensorRegistered: Boolean = false
        private set

    private var isActivityActive: Boolean = false
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    internal val panicEvaluator = FaceDownPanicEvaluator()

    internal val panicSensorListener: SensorEventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
            if (event.values.size < 3) return
            val state = viewModel.uiState.value
            if (!state.isUnlocked || !state.isPanicLockEnabled || isLaunchingDocumentPicker) return
            if (panicEvaluator.onSample(event.values[0], event.values[1], event.values[2])) {
                unregisterPanicSensor()
                viewModel.lockVault()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var pendingRestoreDocumentId: String? = null
    private var pendingMediaDeleteFileName: String? = null
    private var pendingCameraPurpose: CameraPermissionPurpose = CameraPermissionPurpose.PRIVATE_CAMERA

    private enum class CameraPermissionPurpose {
        PRIVATE_CAMERA,
        INTRUDER_SNAP
    }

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

    private val launcherDisguiseManager: LauncherDisguiseManager by lazy {
        LauncherDisguiseManager(applicationContext)
    }

    private val intruderSnapCapturer: IntruderSnapCapturer by lazy {
        IntruderSnapCapturer(applicationContext)
    }

    internal val viewModel: VaultViewModel by viewModels {
        viewModelFactoryOverride ?: VaultViewModel.provideFactory(
            repository = vaultRepository,
            pinSecurityManager = pinSecurityManager,
            launcherDisguiseManager = launcherDisguiseManager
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

    private val cameraPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onCameraPermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            isLaunchingDocumentPicker = savedInstanceState.getBoolean(KEY_LAUNCHING_PICKER, false)
            isLaunchingExternalViewer = savedInstanceState.getBoolean(KEY_LAUNCHING_VIEWER, false)
            isLaunchingSystemDialog = savedInstanceState.getBoolean(KEY_LAUNCHING_SYSTEM_DIALOG, false)
            pendingRestoreDocumentId = savedInstanceState.getString(KEY_PENDING_RESTORE_ID)
            pendingMediaDeleteFileName = savedInstanceState.getString(KEY_PENDING_MEDIA_DELETE_NAME)
            val savedPurpose = savedInstanceState.getString(KEY_CAMERA_PURPOSE)
            pendingCameraPurpose = runCatching {
                if (savedPurpose != null) CameraPermissionPurpose.valueOf(savedPurpose) else CameraPermissionPurpose.PRIVATE_CAMERA
            }.getOrDefault(CameraPermissionPurpose.PRIVATE_CAMERA)
        }

        // Apply initial FLAG_SECURE state and sync reactively across UI state updates.
        syncScreenProtectionFlag(viewModel.uiState.value.isScreenProtectionEnabled)
        enableEdgeToEdge()

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        lifecycleScope.launch {
            viewModel.uiState.collect { state ->
                syncPanicSensorRegistration(state)
                syncScreenProtectionFlag(state.isScreenProtectionEnabled)
            }
        }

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

                LaunchedEffect(uiState.pendingIntruderCaptureLogId, uiState.isUnlocked) {
                    val logId = uiState.pendingIntruderCaptureLogId ?: return@LaunchedEffect
                    viewModel.consumePendingIntruderCapture()
                    if (uiState.isUnlocked) return@LaunchedEffect
                    intruderSnapCapturer.captureSilentFrontSnap(this@MainActivity) { jpegBytes ->
                        if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                            viewModel.onIntruderPhotoCaptured(logId, jpegBytes)
                        }
                    }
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
                    onSubmitCalculatorPin = { pin, onResult ->
                        viewModel.submitPin(pin, onResult)
                    },
                    onSetVaultPin = viewModel::setVaultPin,
                    onRemoveVaultPin = viewModel::removeVaultPin,
                    onSetDecoyPin = viewModel::setDecoyPin,
                    onRemoveDecoyPin = viewModel::removeDecoyPin,
                    onSetPanicLockEnabled = viewModel::setPanicLockEnabled,
                    onSetScreenProtectionEnabled = viewModel::setScreenProtectionEnabled,
                    onSetCalculatorDisguiseEnabled = viewModel::setCalculatorDisguiseEnabled,
                    onSetIntruderSnapEnabled = ::requestEnableIntruderSnap,
                    onViewBreakInSnap = viewModel::openBreakInSnap,
                    onClearBreakInLogs = viewModel::clearBreakInLogs,
                    onConsumePinSettingsRequest = viewModel::consumeOpenPinSettingsRequest,
                    onRequestBackupExport = viewModel::requestBackupExport,
                    onRequestBackupImportPicker = viewModel::requestBackupImportPicker,
                    onConfirmBackupImport = viewModel::confirmBackupImport,
                    onCancelBackupImport = viewModel::cancelBackupImport,
                    onLockClick = { viewModel.lockVault() },
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onSelectFolder = viewModel::selectFolderFilter,
                    onToggleViewMode = viewModel::toggleViewMode,
                    onRequestGridThumbnail = viewModel::requestGridThumbnail,
                    onCreateFolder = viewModel::createFolder,
                    onRenameFolder = viewModel::renameFolder,
                    onDeleteFolder = viewModel::deleteFolder,
                    onUpdateItemFolder = viewModel::updateItemFolder,
                    onNewNoteClick = { viewModel.openNewNoteEditor() },
                    onEditNoteFromViewer = viewModel::openEditNoteEditor,
                    onSaveNote = { title, content, folder ->
                        viewModel.saveNote(title, content, folder)
                    },
                    onDismissNoteEditor = viewModel::closeNoteEditor,
                    onPrivateCameraClick = ::requestOpenPrivateCamera,
                    onDismissPrivateCamera = viewModel::closePrivateCamera,
                    onCapturePrivatePhoto = viewModel::saveCapturedPrivatePhoto,
                    onPrivateCameraError = viewModel::reportError,
                    onImportClick = { launchOpenDocumentPicker() },
                    onOpenDocument = viewModel::requestOpenDocument,
                    onCloseViewer = viewModel::closeDocumentViewer,
                    onOpenDocumentExternally = viewModel::openDocumentExternally,
                    onRestoreDocument = viewModel::requestRestoreDocument,
                    onDeleteDocument = viewModel::deleteDocument,
                    onRestoreTrashedFile = viewModel::restoreTrashedFile,
                    onPermanentlyDeleteTrashedFile = viewModel::permanentlyDeleteTrashedFile,
                    onEmptyTrash = viewModel::emptyTrash,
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
            syncPanicSensorRegistration()
            launchAction()
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            syncPanicSensorRegistration()
            viewModel.reportError(
                t.message ?: "Unable to launch system document picker."
            )
        }
    }

    internal fun onDocumentPickerResult(selectedUri: Uri?) {
        isLaunchingDocumentPicker = false
        syncPanicSensorRegistration()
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
            syncPanicSensorRegistration()
            createDocumentLauncher.launch(createIntent)
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            pendingRestoreDocumentId = null
            syncPanicSensorRegistration()
            viewModel.reportError(
                t.message ?: "Unable to launch destination picker for restore."
            )
        }
    }

    internal fun onRestorePickerResult(resultCode: Int, destinationUri: Uri?) {
        isLaunchingDocumentPicker = false
        syncPanicSensorRegistration()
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
            syncPanicSensorRegistration()
            backupExportLauncher.launch(createIntent)
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            syncPanicSensorRegistration()
            viewModel.cancelBackupExport()
            viewModel.reportError(
                t.message ?: "Unable to launch destination picker for encrypted backup."
            )
        }
    }

    internal fun onBackupExportPickerResult(resultCode: Int, destinationUri: Uri?) {
        isLaunchingDocumentPicker = false
        syncPanicSensorRegistration()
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
        syncPanicSensorRegistration()
        viewModel.onBackupImportUriSelected(selectedUri)
    }

    internal fun requestOpenPrivateCamera() {
        if (!viewModel.uiState.value.isUnlocked) return
        val hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            viewModel.openPrivateCamera()
        } else {
            pendingCameraPurpose = CameraPermissionPurpose.PRIVATE_CAMERA
            launchDocumentPickerSafely {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    internal fun requestEnableIntruderSnap(enabled: Boolean) {
        val state = viewModel.uiState.value
        if (!state.isUnlocked || state.isDecoySession) return
        if (!enabled) {
            viewModel.setIntruderSnapEnabled(false)
            return
        }
        val hasPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            viewModel.setIntruderSnapEnabled(true)
        } else {
            pendingCameraPurpose = CameraPermissionPurpose.INTRUDER_SNAP
            launchDocumentPickerSafely {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    internal fun onCameraPermissionResult(granted: Boolean) {
        isLaunchingDocumentPicker = false
        syncPanicSensorRegistration()
        val purpose = pendingCameraPurpose
        pendingCameraPurpose = CameraPermissionPurpose.PRIVATE_CAMERA
        when (purpose) {
            CameraPermissionPurpose.PRIVATE_CAMERA -> {
                if (granted) {
                    viewModel.openPrivateCamera()
                } else {
                    viewModel.reportError(
                        "Camera permission is required for Zero-Gallery Private Camera."
                    )
                }
            }
            CameraPermissionPurpose.INTRUDER_SNAP -> {
                if (granted) {
                    viewModel.setIntruderSnapEnabled(true)
                } else {
                    viewModel.setIntruderSnapEnabled(false)
                    viewModel.reportError(
                        "Camera permission is required for Intruder Selfie audit captures."
                    )
                }
            }
        }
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
        outState.putString(KEY_CAMERA_PURPOSE, pendingCameraPurpose.name)
    }

    override fun onResume() {
        super.onResume()
        // ActivityResult callbacks execute before onResume(); clear transient guards defensively.
        isActivityActive = true
        isLaunchingDocumentPicker = false
        isLaunchingExternalViewer = false
        isLaunchingSystemDialog = false
        syncPanicSensorRegistration()
    }

    override fun onPause() {
        isActivityActive = false
        unregisterPanicSensor()
        super.onPause()
    }

    override fun onStop() {
        unregisterPanicSensor()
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

    internal fun syncScreenProtectionFlag(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    internal fun syncPanicSensorRegistration(uiState: VaultUiState = viewModel.uiState.value) {
        val shouldListen = isActivityActive &&
            uiState.isUnlocked &&
            uiState.isPanicLockEnabled &&
            !isLaunchingDocumentPicker
        if (shouldListen) {
            registerPanicSensorIfNeeded()
        } else {
            unregisterPanicSensor()
        }
    }

    private fun registerPanicSensorIfNeeded() {
        if (isPanicSensorRegistered) return
        val manager = sensorManager
            ?: (getSystemService(Context.SENSOR_SERVICE) as? SensorManager)?.also { sensorManager = it }
            ?: return
        val sensor = accelerometer
            ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.also { accelerometer = it }
            ?: return
        panicEvaluator.reset()
        if (manager.registerListener(panicSensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
            isPanicSensorRegistered = true
        }
    }

    private fun unregisterPanicSensor() {
        if (!isPanicSensorRegistered) return
        sensorManager?.unregisterListener(panicSensorListener)
        isPanicSensorRegistered = false
        panicEvaluator.reset()
    }

    internal companion object {
        private const val KEY_LAUNCHING_PICKER = "state_launching_picker"
        private const val KEY_LAUNCHING_VIEWER = "state_launching_viewer"
        private const val KEY_LAUNCHING_SYSTEM_DIALOG = "state_launching_system_dialog"
        private const val KEY_PENDING_RESTORE_ID = "state_pending_restore_id"
        private const val KEY_PENDING_MEDIA_DELETE_NAME = "state_pending_media_delete_name"
        private const val KEY_CAMERA_PURPOSE = "state_camera_purpose"

        internal var viewModelFactoryOverride: ViewModelProvider.Factory? = null
    }
}
