package com.cactus.goponbox.ui

import android.net.Uri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.BiometricAuthManager
import com.cactus.goponbox.security.BiometricAuthResult
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.security.PinVerificationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MVVM ViewModel coordinating vault lock state, biometric & custom PIN authentication, SAF
 * document import (with best-effort source deletion), decrypted device restore export, search
 * filtering, and secure temp cache cleanup.
 */
class VaultViewModel(
    private val repository: VaultRepository,
    private val biometricAuthManager: BiometricAuthManager = BiometricAuthManager(),
    private val pinSecurityManager: PinSecurityManager? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private var cooldownTickerJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeVaultFiles().collect { files ->
                _uiState.update { it.copy(files = files) }
            }
        }
        refreshPinState()
    }

    /**
     * Triggers the hardware-backed biometric prompt via [BiometricAuthManager].
     *
     * When [openPinSettingsOnSuccess] is `true`, successful authentication unlocks the vault
     * and opens the custom PIN setup dialog immediately.
     */
    fun authenticate(
        activity: FragmentActivity,
        openPinSettingsOnSuccess: Boolean = false
    ) {
        clearMessages()
        biometricAuthManager.authenticate(activity) { result ->
            when (result) {
                is BiometricAuthResult.Authenticated ->
                    onAuthenticationSucceeded(openPinSettings = openPinSettingsOnSuccess)
                is BiometricAuthResult.Cancelled ->
                    onAuthenticationFailed("Authentication cancelled.")
                is BiometricAuthResult.Error ->
                    onAuthenticationFailed(result.message)
                is BiometricAuthResult.Unavailable ->
                    onAuthenticationFailed(result.reason)
            }
        }
    }

    /**
     * Unlocks the vault UI after cryptographic/biometric or custom PIN authentication succeeds.
     */
    fun onAuthenticationSucceeded(openPinSettings: Boolean = false) {
        cooldownTickerJob?.cancel()
        cooldownTickerJob = null
        _uiState.update {
            it.copy(
                isUnlocked = true,
                isPinEntryMode = false,
                enteredPin = "",
                pinFailedAttempts = 0,
                pinCooldownRemainingSeconds = 0,
                isVerifyingPin = false,
                openPinSettingsRequested = openPinSettings,
                errorMessage = null
            )
        }
        val manager = pinSecurityManager ?: return
        viewModelScope.launch {
            withContext(ioDispatcher) {
                manager.resetFailedAttempts()
            }
            refreshPinState()
        }
    }

    /**
     * Keeps the vault locked and surfaces [reason] to the lock screen.
     */
    fun onAuthenticationFailed(reason: String) {
        _uiState.update {
            it.copy(
                isUnlocked = false,
                errorMessage = reason
            )
        }
    }

    /**
     * Toggles the custom PIN keypad on the lock screen when a PIN is configured.
     */
    fun togglePinEntryMode(enabled: Boolean) {
        if (_uiState.value.isUnlocked) return
        if (enabled && pinSecurityManager?.isPinConfigured() != true) {
            _uiState.update {
                it.copy(
                    isPinConfigured = false,
                    isPinEntryMode = false,
                    enteredPin = "",
                    errorMessage = "No custom vault PIN configured. Unlock with biometrics to set one."
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isPinEntryMode = enabled,
                enteredPin = "",
                errorMessage = null
            )
        }
        if (enabled) {
            refreshPinState()
        }
    }

    /**
     * Appends a single digit (`0`–`9`) to the transient lock-screen PIN buffer.
     */
    fun onPinDigitEntered(digit: Char) {
        val state = _uiState.value
        if (state.isUnlocked || !state.isPinEntryMode || state.isVerifyingPin) return
        if (state.pinCooldownRemainingSeconds > 0) return
        if (digit !in '0'..'9') return
        if (state.enteredPin.length >= PinSecurityManager.MAX_PIN_LENGTH) return

        _uiState.update {
            it.copy(
                enteredPin = it.enteredPin + digit,
                errorMessage = null
            )
        }
    }

    /**
     * Removes the last digit from the transient lock-screen PIN buffer.
     */
    fun onPinBackspace() {
        val state = _uiState.value
        if (state.isUnlocked || !state.isPinEntryMode || state.isVerifyingPin) return
        if (state.enteredPin.isEmpty()) return

        _uiState.update {
            it.copy(
                enteredPin = it.enteredPin.dropLast(1),
                errorMessage = null
            )
        }
    }

    /**
     * Clears the transient lock-screen PIN buffer.
     */
    fun clearEnteredPin() {
        _uiState.update { it.copy(enteredPin = "", errorMessage = null) }
    }

    /**
     * Submits the currently entered PIN on the lock screen for PBKDF2 + Keystore verification.
     */
    fun submitEnteredPin() {
        unlockWithPin(_uiState.value.enteredPin)
    }

    /**
     * Verifies [candidatePin] via [PinSecurityManager] and unlocks on success or enforces cooldown.
     */
    fun unlockWithPin(candidatePin: String) {
        if (_uiState.value.isUnlocked || _uiState.value.isVerifyingPin) return
        val manager = pinSecurityManager
        if (manager == null) {
            onAuthenticationFailed("Custom vault PIN manager is unavailable.")
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isVerifyingPin = true, errorMessage = null, statusMessage = null)
            }
            try {
                val result = withContext(ioDispatcher) {
                    manager.verifyPin(candidatePin)
                }
                // Never retain submitted candidate digits in UI state after verification.
                _uiState.update { it.copy(enteredPin = "", isVerifyingPin = false) }
                when (result) {
                    is PinVerificationResult.Success -> {
                        onAuthenticationSucceeded(openPinSettings = false)
                    }
                    is PinVerificationResult.InvalidFormat -> {
                        onAuthenticationFailed(result.reason)
                    }
                    is PinVerificationResult.Incorrect -> {
                        _uiState.update {
                            it.copy(
                                isUnlocked = false,
                                pinFailedAttempts = result.failedAttempts,
                                pinCooldownRemainingSeconds = 0,
                                errorMessage = "Incorrect PIN. ${result.remainingAttempts} attempt${if (result.remainingAttempts == 1) "" else "s"} remaining before cooldown."
                            )
                        }
                    }
                    is PinVerificationResult.CooldownActive -> {
                        val seconds = millisToWholeSeconds(result.remainingMillis)
                        _uiState.update {
                            it.copy(
                                isUnlocked = false,
                                pinFailedAttempts = result.failedAttempts,
                                pinCooldownRemainingSeconds = seconds,
                                errorMessage = cooldownMessage(seconds)
                            )
                        }
                        startCooldownTicker()
                    }
                    is PinVerificationResult.NotConfigured -> {
                        _uiState.update {
                            it.copy(
                                isUnlocked = false,
                                isPinConfigured = false,
                                isPinEntryMode = false,
                                pinFailedAttempts = 0,
                                pinCooldownRemainingSeconds = 0,
                                errorMessage = "Vault PIN is not configured."
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(enteredPin = "", isVerifyingPin = false) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        enteredPin = "",
                        isVerifyingPin = false,
                        errorMessage = t.message ?: "Failed to verify vault PIN."
                    )
                }
            }
        }
    }

    /**
     * Configures or updates the 4–6 digit custom vault PIN while unlocked.
     */
    fun setVaultPin(newPin: String, confirmPin: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before configuring PIN.")
            }
            return
        }
        val manager = pinSecurityManager
        if (manager == null) {
            _uiState.update { it.copy(errorMessage = "Custom vault PIN manager is unavailable.") }
            return
        }

        val formatError = manager.validatePinFormat(newPin)
        if (formatError != null) {
            _uiState.update { it.copy(errorMessage = formatError) }
            return
        }
        if (newPin != confirmPin) {
            _uiState.update { it.copy(errorMessage = "PIN confirmation does not match.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            try {
                val wasConfigured = withContext(ioDispatcher) {
                    val existing = manager.isPinConfigured()
                    manager.setPin(newPin)
                    existing
                }
                _uiState.update {
                    it.copy(
                        isPinConfigured = true,
                        pinFailedAttempts = 0,
                        pinCooldownRemainingSeconds = 0,
                        statusMessage = if (wasConfigured) {
                            "Custom vault PIN updated."
                        } else {
                            "Custom vault PIN enabled."
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to save custom vault PIN.")
                }
            }
        }
    }

    /**
     * Removes the configured custom vault PIN while unlocked.
     */
    fun removeVaultPin() {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before removing PIN.")
            }
            return
        }
        val manager = pinSecurityManager
        if (manager == null) {
            _uiState.update { it.copy(errorMessage = "Custom vault PIN manager is unavailable.") }
            return
        }

        viewModelScope.launch {
            withContext(ioDispatcher) {
                manager.clearPin()
            }
            _uiState.update {
                it.copy(
                    isPinConfigured = false,
                    isPinEntryMode = false,
                    enteredPin = "",
                    pinFailedAttempts = 0,
                    pinCooldownRemainingSeconds = 0,
                    errorMessage = null,
                    statusMessage = "Custom vault PIN removed."
                )
            }
        }
    }

    /**
     * Clears [VaultUiState.openPinSettingsRequested] once the UI opens the PIN security dialog.
     */
    fun consumeOpenPinSettingsRequest() {
        _uiState.update { it.copy(openPinSettingsRequested = false) }
    }

    /**
     * Locks the vault immediately, closes any active in-app viewer, clears transient PIN
     * buffers/errors, clears pending viewer/picker intents, and wipes temporary/ephemeral caches.
     */
    fun lockVault() {
        val previousViewer = _uiState.value.activeViewerContent
        cooldownTickerJob?.cancel()
        cooldownTickerJob = null
        _uiState.update {
            it.copy(
                isUnlocked = false,
                isPinEntryMode = false,
                enteredPin = "",
                isVerifyingPin = false,
                openPinSettingsRequested = false,
                isImporting = false,
                isRestoring = false,
                activeFileId = null,
                activeViewerContent = null,
                errorMessage = null,
                statusMessage = null,
                pendingViewUri = null,
                pendingViewMimeType = null,
                pendingMediaDeleteUri = null,
                pendingMediaDeleteName = null,
                pendingRestoreDocument = null
            )
        }
        previousViewer?.dispose()
        viewModelScope.launch {
            repository.clearTempDecryptedFiles()
            repository.clearViewerEphemeralFiles()
        }
        refreshPinState()
    }

    private fun refreshPinState() {
        val manager = pinSecurityManager ?: return
        viewModelScope.launch {
            val (configured, failedAttempts, remainingMs) = withContext(ioDispatcher) {
                Triple(
                    manager.isPinConfigured(),
                    manager.getFailedAttempts(),
                    manager.getCooldownRemainingMillis()
                )
            }
            val remainingSeconds = if (remainingMs > 0L) millisToWholeSeconds(remainingMs) else 0
            _uiState.update {
                it.copy(
                    isPinConfigured = configured,
                    pinFailedAttempts = failedAttempts,
                    pinCooldownRemainingSeconds = remainingSeconds,
                    isPinEntryMode = if (configured) it.isPinEntryMode else false
                )
            }
            if (remainingSeconds > 0 && !_uiState.value.isUnlocked) {
                startCooldownTicker()
            }
        }
    }

    private fun startCooldownTicker() {
        val manager = pinSecurityManager ?: return
        cooldownTickerJob?.cancel()
        cooldownTickerJob = viewModelScope.launch {
            while (true) {
                val remainingMs = withContext(ioDispatcher) {
                    manager.getCooldownRemainingMillis()
                }
                if (remainingMs <= 0L || _uiState.value.isUnlocked) {
                    _uiState.update { state ->
                        val clearCooldownError =
                            state.pinCooldownRemainingSeconds > 0 &&
                                state.errorMessage?.startsWith("Too many incorrect PIN attempts") == true
                        state.copy(
                            pinCooldownRemainingSeconds = 0,
                            errorMessage = if (clearCooldownError) null else state.errorMessage
                        )
                    }
                    break
                }
                val seconds = millisToWholeSeconds(remainingMs)
                _uiState.update { state ->
                    val updatedError = if (state.isPinEntryMode || state.errorMessage?.startsWith("Too many incorrect PIN attempts") == true) {
                        cooldownMessage(seconds)
                    } else {
                        state.errorMessage
                    }
                    state.copy(
                        pinCooldownRemainingSeconds = seconds,
                        errorMessage = updatedError
                    )
                }
                delay(1_000L)
            }
        }
    }

    /**
     * Updates the active search filter applied to [VaultUiState.filteredFiles].
     */
    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    /**
     * Imports and AES-256-GCM encrypts a user-selected SAF document [uri] when unlocked,
     * then attempts to delete the source document or queues a MediaStore confirmation request.
     */
    fun importDocument(uri: Uri) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before importing documents.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(isImporting = true, errorMessage = null, statusMessage = null)
            }
            try {
                val result = repository.importDocument(uri)
                result.fold(
                    onSuccess = { outcome ->
                        val name = outcome.document.originalName
                        if (outcome.sourceDeleted) {
                            _uiState.update {
                                it.copy(
                                    isImporting = false,
                                    pendingMediaDeleteUri = null,
                                    pendingMediaDeleteName = null,
                                    statusMessage = "Moved \"$name\" into vault and deleted original."
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isImporting = false,
                                    pendingMediaDeleteUri = outcome.pendingMediaDeleteUri,
                                    pendingMediaDeleteName = name,
                                    statusMessage = MANUAL_DELETE_STATUS
                                )
                            }
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isImporting = false,
                                errorMessage = error.message ?: "Failed to import document."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isImporting = false) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        errorMessage = t.message ?: "Failed to import document."
                    )
                }
            }
        }
    }

    /**
     * Clears [VaultUiState.pendingMediaDeleteUri] and [VaultUiState.pendingMediaDeleteName].
     */
    fun consumePendingMediaDelete() {
        _uiState.update {
            it.copy(
                pendingMediaDeleteUri = null,
                pendingMediaDeleteName = null
            )
        }
    }

    /**
     * Updates the status message after Android's `MediaStore.createDeleteRequest` dialog finishes
     * or when automatic source deletion is unavailable.
     */
    fun onMediaDeleteResult(deleted: Boolean, documentName: String?) {
        val message = if (deleted) {
            val label = documentName?.let { "\"$it\"" } ?: "document"
            "Moved $label into vault and deleted original."
        } else {
            MANUAL_DELETE_STATUS
        }
        _uiState.update {
            it.copy(
                pendingMediaDeleteUri = null,
                pendingMediaDeleteName = null,
                statusMessage = message
            )
        }
    }

    /**
     * Requests the destination save picker for restoring [fileId] back to device storage.
     */
    fun requestRestoreDocument(fileId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before restoring documents.")
            }
            return
        }

        val target = _uiState.value.files.firstOrNull { it.id == fileId }
        if (target == null) {
            _uiState.update {
                it.copy(errorMessage = "Document no longer exists in vault.")
            }
            return
        }

        _uiState.update {
            it.copy(
                pendingRestoreDocument = target,
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    /**
     * Clears [VaultUiState.pendingRestoreDocument] once the Activity launches the save picker.
     */
    fun consumePendingRestoreRequest() {
        _uiState.update { it.copy(pendingRestoreDocument = null) }
    }

    /**
     * Decrypts [documentId] directly to [destinationUri] and removes it from the vault.
     */
    fun restoreDocumentToUri(documentId: String, destinationUri: Uri) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before restoring documents.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRestoring = true,
                    activeFileId = documentId,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val result = repository.exportDecryptedToUri(documentId, destinationUri)
                result.fold(
                    onSuccess = { entity ->
                        _uiState.update {
                            it.copy(
                                isRestoring = false,
                                activeFileId = null,
                                statusMessage = "Restored '${entity.originalName}' to device storage."
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isRestoring = false,
                                activeFileId = null,
                                errorMessage = error.message ?: "Failed to restore document."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isRestoring = false, activeFileId = null) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRestoring = false,
                        activeFileId = null,
                        errorMessage = t.message ?: "Failed to restore document."
                    )
                }
            }
        }
    }

    /**
     * Decrypts and opens [fileId] inside the zero-leak in-app viewer (`InAppDocumentViewer`),
     * routing images, text, and media via memory and PDFs via `viewer_ephemeral`, while routing
     * unsupported file formats to a metadata preview with explicit external-app fallback.
     */
    fun requestOpenDocument(fileId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before opening documents.")
            }
            return
        }

        val targetEntity = _uiState.value.files.firstOrNull { it.id == fileId }
        if (targetEntity == null) {
            _uiState.update {
                it.copy(errorMessage = "Document no longer exists in vault.")
            }
            return
        }

        val previousViewer = _uiState.value.activeViewerContent
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeFileId = fileId,
                    activeViewerContent = null,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            previousViewer?.dispose()

            try {
                val viewerContent: VaultViewerContent = when (
                    val format = classifyViewerFormat(targetEntity.mimeType, targetEntity.originalName)
                ) {
                    VaultViewerFormat.IMAGE -> {
                        val bytes = repository.decryptDocumentBytes(fileId)
                        VaultViewerContent.ImageContent(targetEntity, bytes)
                    }
                    VaultViewerFormat.PDF -> {
                        val session = repository.openEphemeralPdf(fileId)
                        VaultViewerContent.PdfContent(targetEntity, session)
                    }
                    VaultViewerFormat.TEXT -> {
                        val bytes = repository.decryptDocumentBytes(fileId)
                        val preview = try {
                            decodeTextPreview(bytes)
                        } finally {
                            bytes.fill(0)
                        }
                        VaultViewerContent.TextContent(
                            document = targetEntity,
                            text = preview.text,
                            lineCount = preview.lineCount,
                            isTruncated = preview.isTruncated
                        )
                    }
                    VaultViewerFormat.AUDIO, VaultViewerFormat.VIDEO -> {
                        val bytes = repository.decryptDocumentBytes(fileId)
                        VaultViewerContent.MediaContent(
                            document = targetEntity,
                            bytes = bytes,
                            isVideo = format == VaultViewerFormat.VIDEO
                        )
                    }
                    VaultViewerFormat.UNSUPPORTED -> {
                        VaultViewerContent.UnsupportedContent(targetEntity)
                    }
                }

                _uiState.update {
                    it.copy(
                        activeFileId = null,
                        activeViewerContent = viewerContent
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(activeFileId = null) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        activeFileId = null,
                        activeViewerContent = null,
                        errorMessage = t.message ?: "Failed to decrypt document."
                    )
                }
            }
        }
    }

    /**
     * Closes the active in-app document viewer, zeroes decrypted byte buffers, and wipes any
     * ephemeral PDF file immediately.
     */
    fun closeDocumentViewer() {
        val currentViewer = _uiState.value.activeViewerContent ?: return
        _uiState.update { it.copy(activeViewerContent = null) }
        currentViewer.dispose()
        viewModelScope.launch {
            repository.clearViewerEphemeralFiles()
        }
    }

    /**
     * Explicit fallback handoff for unsupported formats: decrypts [fileId] into scoped
     * `decrypted_temp` storage and exposes a `FileProvider` URI for external `Intent.ACTION_VIEW`.
     */
    fun openDocumentExternally(fileId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before opening documents.")
            }
            return
        }

        val mimeType = _uiState.value.files
            .firstOrNull { it.id == fileId }
            ?.mimeType
            ?: "application/octet-stream"

        viewModelScope.launch {
            _uiState.update {
                it.copy(activeFileId = fileId, errorMessage = null, statusMessage = null)
            }
            val result = repository.prepareTempDecryptedUri(fileId)
            result.fold(
                onSuccess = { uri ->
                    _uiState.update {
                        it.copy(
                            activeFileId = null,
                            pendingViewUri = uri,
                            pendingViewMimeType = mimeType
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            activeFileId = null,
                            errorMessage = error.message ?: "Failed to decrypt document."
                        )
                    }
                }
            )
        }
    }

    /**
     * Clears [VaultUiState.pendingViewUri] and [VaultUiState.pendingViewMimeType] once handled.
     */
    fun consumePendingViewIntent() {
        _uiState.update {
            it.copy(
                pendingViewUri = null,
                pendingViewMimeType = null
            )
        }
    }

    /**
     * Deletes the encrypted blob, temp preview, and Room metadata for [fileId].
     */
    fun deleteDocument(fileId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before deleting documents.")
            }
            return
        }

        val targetName = _uiState.value.files.firstOrNull { it.id == fileId }?.originalName
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.deleteVaultFile(fileId)
            result.fold(
                onSuccess = {
                    val label = targetName?.let { "\"$it\"" } ?: "Document"
                    _uiState.update {
                        it.copy(statusMessage = "Deleted $label from vault.")
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to delete document.")
                    }
                }
            )
        }
    }

    /**
     * Clears transient status and error banners.
     */
    fun clearMessages() {
        _uiState.update {
            it.copy(errorMessage = null, statusMessage = null)
        }
    }

    /**
     * Surfaces an operational or viewer dispatch error cleanly in UI state.
     */
    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    /**
     * Surfaces an external viewer dispatch error cleanly in UI state.
     */
    fun reportViewerError(message: String) {
        reportError(message)
    }

    private fun millisToWholeSeconds(millis: Long): Int {
        return ((millis + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    private fun cooldownMessage(seconds: Int): String {
        return "Too many incorrect PIN attempts. Wait ${seconds}s or unlock with biometrics."
    }

    companion object {
        const val MANUAL_DELETE_STATUS =
            "Encrypted in vault. Original file could not be removed automatically — delete it manually if desired."

        fun provideFactory(
            repository: VaultRepository,
            biometricAuthManager: BiometricAuthManager = BiometricAuthManager(),
            pinSecurityManager: PinSecurityManager? = null,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(VaultViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return VaultViewModel(
                        repository = repository,
                        biometricAuthManager = biometricAuthManager,
                        pinSecurityManager = pinSecurityManager,
                        ioDispatcher = ioDispatcher
                    ) as T
                }
            }
        }
    }
}
