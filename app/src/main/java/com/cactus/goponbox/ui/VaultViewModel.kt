package com.cactus.goponbox.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.BiometricAuthManager
import com.cactus.goponbox.security.BiometricAuthResult
import com.cactus.goponbox.security.CorruptedBackupException
import com.cactus.goponbox.security.InvalidBackupPassphraseException
import com.cactus.goponbox.security.LauncherDisguiseManager
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.security.PinUnlockMode
import com.cactus.goponbox.security.PinVerificationResult
import com.cactus.goponbox.security.PrivateCameraCapture
import com.cactus.goponbox.security.VaultBackupManager
import java.io.FileNotFoundException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MVVM ViewModel coordinating vault lock state, biometric & custom PIN authentication, SAF
 * document import (with best-effort source deletion), decrypted device restore export, search
 * filtering, and secure temp cache cleanup.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModel(
    private val repository: VaultRepository,
    private val biometricAuthManager: BiometricAuthManager = BiometricAuthManager(),
    private val pinSecurityManager: PinSecurityManager? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val backupManager: VaultBackupManager = VaultBackupManager(repository, ioDispatcher),
    private val launcherDisguiseManager: LauncherDisguiseManager? = null,
    private val pdfThumbnailRenderer: (Context, ByteArray, Int) -> Bitmap? =
        MediaDecodeOptimizer::renderPdfFirstPageThumbnail
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        VaultUiState(
            isPanicLockEnabled = repository.isPanicLockEnabled(),
            isScreenProtectionEnabled = repository.isScreenProtectionEnabled(),
            isCalculatorDisguiseEnabled = launcherDisguiseManager?.isCalculatorDisguiseEnabled() ?: false,
            isIntruderSnapEnabled = repository.isIntruderSnapEnabled(),
            isGridView = repository.isGridViewEnabled()
        )
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private var cooldownTickerJob: Job? = null
    private var viewerLoadJob: Job? = null
    private val thumbnailJobs = mutableMapOf<String, Job>()
    private var pendingExportPassphrase: CharArray? = null

    init {
        val modeFlow = uiState.map { it.isDecoySession }.distinctUntilChanged()
        viewModelScope.launch {
            modeFlow.flatMapLatest { isDecoy ->
                repository.observeVaultFiles(isDecoy = isDecoy)
            }.collect { files ->
                _uiState.update { state ->
                    state.copy(
                        files = files,
                        selectedFolder = resolveRetainedFolderFilter(
                            selectedFolder = state.selectedFolder,
                            persistedFolders = state.folders,
                            decoySessionFolders = state.decoySessionFolders,
                            files = files,
                            isDecoy = state.isDecoySession
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            modeFlow.flatMapLatest { isDecoy ->
                repository.observeFolderNames(isDecoy = isDecoy)
            }.collect { folderNames ->
                _uiState.update { state ->
                    state.copy(
                        folders = folderNames,
                        selectedFolder = resolveRetainedFolderFilter(
                            selectedFolder = state.selectedFolder,
                            persistedFolders = folderNames,
                            decoySessionFolders = state.decoySessionFolders,
                            files = state.files,
                            isDecoy = state.isDecoySession
                        )
                    )
                }
            }
        }
        val primaryLogAccessFlow = uiState
            .map { it.isUnlocked && !it.isDecoySession }
            .distinctUntilChanged()
        viewModelScope.launch {
            primaryLogAccessFlow.flatMapLatest { canViewLogs ->
                if (canViewLogs) repository.observeBreakInLogs() else flowOf(emptyList())
            }.collect { logs ->
                _uiState.update { it.copy(breakInLogs = logs) }
            }
        }
        val trashedAccessFlow = uiState
            .map { it.isUnlocked to it.isDecoySession }
            .distinctUntilChanged()
        viewModelScope.launch {
            trashedAccessFlow.flatMapLatest { (unlocked, isDecoy) ->
                if (unlocked) repository.observeTrashedFiles(isDecoy) else flowOf(emptyList())
            }.collect { trashed ->
                _uiState.update { it.copy(trashedFiles = trashed) }
            }
        }
        refreshPinState()
    }

    private fun resolveRetainedFolderFilter(
        selectedFolder: String?,
        persistedFolders: List<String>,
        decoySessionFolders: List<String>,
        files: List<VaultFileEntity>,
        isDecoy: Boolean
    ): String? {
        if (selectedFolder == null || VaultUiState.isVirtualFilterToken(selectedFolder)) {
            return selectedFolder
        }
        val existsInVault = selectedFolder in persistedFolders ||
            (isDecoy && selectedFolder in decoySessionFolders) ||
            files.any { it.folderName == selectedFolder }
        return if (existsInVault) selectedFolder else null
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
    fun onAuthenticationSucceeded(
        openPinSettings: Boolean = false,
        isDecoySession: Boolean = false
    ) {
        cooldownTickerJob?.cancel()
        cooldownTickerJob = null
        _uiState.update {
            it.copy(
                isUnlocked = true,
                isDecoySession = isDecoySession,
                isPinEntryMode = false,
                enteredPin = "",
                pinFailedAttempts = 0,
                pinCooldownRemainingSeconds = 0,
                isVerifyingPin = false,
                openPinSettingsRequested = openPinSettings && !isDecoySession,
                pendingIntruderCaptureLogId = null,
                decoySessionFolders = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            pinSecurityManager?.let { manager ->
                withContext(ioDispatcher) {
                    manager.resetFailedAttempts()
                }
                refreshPinState()
            }
            try {
                repository.purgeExpiredTrash()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                0
            }
            if (!isDecoySession) {
                val recoveredCount = try {
                    repository.recoverOrphanedBlobs(isDecoy = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    0
                }
                if (recoveredCount > 0 && _uiState.value.isUnlocked && !_uiState.value.isDecoySession) {
                    _uiState.update { state ->
                        if (!state.isUnlocked || state.isDecoySession || state.statusMessage != null) {
                            state
                        } else {
                            state.copy(
                                statusMessage = "Recovered $recoveredCount previous vault file${if (recoveredCount == 1) "" else "s"}"
                            )
                        }
                    }
                }
            }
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
        submitPin(_uiState.value.enteredPin)
    }

    /**
     * Verifies [candidatePin] via [PinSecurityManager] and optionally notifies [onCompleted] with
     * whether the vault unlocked (`true` for primary or decoy mode, `false` otherwise).
     */
    fun submitPin(
        candidatePin: String,
        onCompleted: ((unlocked: Boolean) -> Unit)? = null
    ) {
        unlockWithPin(candidatePin, onCompleted)
    }

    /**
     * Verifies [candidatePin] via [PinSecurityManager] and unlocks on success or enforces cooldown.
     */
    fun unlockWithPin(
        candidatePin: String,
        onCompleted: ((unlocked: Boolean) -> Unit)? = null
    ) {
        if (_uiState.value.isUnlocked || _uiState.value.isVerifyingPin) {
            onCompleted?.invoke(false)
            return
        }
        val manager = pinSecurityManager
        if (manager == null) {
            if (_uiState.value.isCalculatorDisguiseEnabled) {
                _uiState.update { it.copy(isUnlocked = false, errorMessage = null) }
            } else {
                onAuthenticationFailed("Custom vault PIN manager is unavailable.")
            }
            onCompleted?.invoke(false)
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
                    is PinVerificationResult.Unlocked -> {
                        onAuthenticationSucceeded(
                            openPinSettings = false,
                            isDecoySession = result.mode == PinUnlockMode.VALID_DECOY
                        )
                        onCompleted?.invoke(true)
                    }
                    is PinVerificationResult.InvalidFormat -> {
                        if (_uiState.value.isCalculatorDisguiseEnabled) {
                            _uiState.update { it.copy(isUnlocked = false, errorMessage = null) }
                        } else {
                            onAuthenticationFailed(result.reason)
                        }
                        onCompleted?.invoke(false)
                    }
                    is PinVerificationResult.Incorrect -> {
                        val errorText = if (_uiState.value.isCalculatorDisguiseEnabled) {
                            null
                        } else {
                            "Incorrect PIN. ${result.remainingAttempts} attempt${if (result.remainingAttempts == 1) "" else "s"} remaining before cooldown."
                        }
                        recordFailedAttemptAndMaybeQueueSnap(
                            consecutiveFailures = result.failedAttempts,
                            triggeredLockout = false,
                            cooldownSeconds = 0,
                            errorMessage = errorText
                        )
                        onCompleted?.invoke(false)
                    }
                    is PinVerificationResult.CooldownActive -> {
                        val seconds = millisToWholeSeconds(result.remainingMillis)
                        val errorText = if (_uiState.value.isCalculatorDisguiseEnabled) {
                            null
                        } else {
                            cooldownMessage(seconds)
                        }
                        recordFailedAttemptAndMaybeQueueSnap(
                            consecutiveFailures = result.failedAttempts,
                            triggeredLockout = true,
                            cooldownSeconds = seconds,
                            errorMessage = errorText
                        )
                        onCompleted?.invoke(false)
                    }
                    is PinVerificationResult.NotConfigured -> {
                        _uiState.update {
                            it.copy(
                                isUnlocked = false,
                                isPinConfigured = false,
                                isPinEntryMode = false,
                                pinFailedAttempts = 0,
                                pinCooldownRemainingSeconds = 0,
                                errorMessage = if (it.isCalculatorDisguiseEnabled) null else "Vault PIN is not configured."
                            )
                        }
                        onCompleted?.invoke(false)
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(enteredPin = "", isVerifyingPin = false) }
                onCompleted?.invoke(false)
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        enteredPin = "",
                        isVerifyingPin = false,
                        errorMessage = if (it.isCalculatorDisguiseEnabled) {
                            null
                        } else {
                            t.message ?: "Failed to verify vault PIN."
                        }
                    )
                }
                onCompleted?.invoke(false)
            }
        }
    }

    /**
     * Configures or updates the 4–6 digit custom vault PIN while unlocked in primary mode.
     */
    fun setVaultPin(newPin: String, confirmPin: String) {
        if (!_uiState.value.isUnlocked || _uiState.value.isDecoySession) {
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
                val (wasConfigured, decoyConfigured) = withContext(ioDispatcher) {
                    val existing = manager.isPinConfigured()
                    manager.setPin(newPin)
                    existing to manager.isDecoyPinConfigured()
                }
                _uiState.update {
                    it.copy(
                        isPinConfigured = true,
                        isDecoyPinConfigured = decoyConfigured,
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
     * Removes the configured custom vault PIN (and any linked decoy PIN) while unlocked in primary mode.
     */
    fun removeVaultPin() {
        if (!_uiState.value.isUnlocked || _uiState.value.isDecoySession) {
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
                if (launcherDisguiseManager?.isCalculatorDisguiseEnabled() == true) {
                    launcherDisguiseManager.setCalculatorDisguiseEnabled(false)
                }
            }
            _uiState.update {
                it.copy(
                    isPinConfigured = false,
                    isDecoyPinConfigured = false,
                    isCalculatorDisguiseEnabled = false,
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
     * Configures or updates the 4–6 digit Decoy Vault PIN while unlocked in primary mode (`!isDecoySession`).
     */
    fun setDecoyPin(decoyPin: String, confirmPin: String) {
        if (!_uiState.value.isUnlocked || _uiState.value.isDecoySession) {
            _uiState.update {
                it.copy(errorMessage = "Decoy PIN settings are unavailable right now.")
            }
            return
        }
        val manager = pinSecurityManager
        if (manager == null) {
            _uiState.update { it.copy(errorMessage = "Custom vault PIN manager is unavailable.") }
            return
        }

        val formatError = manager.validatePinFormat(decoyPin)
        if (formatError != null) {
            _uiState.update { it.copy(errorMessage = formatError) }
            return
        }
        if (decoyPin != confirmPin) {
            _uiState.update { it.copy(errorMessage = "Decoy PIN confirmation does not match.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            try {
                val wasConfigured = withContext(ioDispatcher) {
                    val existing = manager.isDecoyPinConfigured()
                    manager.setDecoyPin(decoyPin)
                    existing
                }
                _uiState.update {
                    it.copy(
                        isDecoyPinConfigured = true,
                        statusMessage = if (wasConfigured) {
                            "Decoy vault PIN updated."
                        } else {
                            "Decoy vault PIN enabled."
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to save decoy PIN.")
                }
            }
        }
    }

    /**
     * Removes the configured Decoy Vault PIN while keeping the primary PIN intact.
     */
    fun removeDecoyPin() {
        if (!_uiState.value.isUnlocked || _uiState.value.isDecoySession) {
            _uiState.update {
                it.copy(errorMessage = "Decoy PIN settings are unavailable right now.")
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
                manager.clearDecoyPin()
            }
            _uiState.update {
                it.copy(
                    isDecoyPinConfigured = false,
                    errorMessage = null,
                    statusMessage = "Decoy vault PIN removed."
                )
            }
        }
    }

    /**
     * Persists the Face-Down Panic Lock preference cleanly across sessions.
     */
    fun setPanicLockEnabled(enabled: Boolean) {
        repository.setPanicLockEnabled(enabled)
        _uiState.update {
            it.copy(
                isPanicLockEnabled = enabled,
                statusMessage = if (enabled) {
                    "Face-down panic lock enabled."
                } else {
                    "Face-down panic lock disabled."
                }
            )
        }
    }

    /**
     * Toggles live window `FLAG_SECURE` screen protection. Allowed only when unlocked in the
     * primary vault (`!isDecoySession`).
     */
    fun setScreenProtectionEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (!state.isUnlocked || state.isDecoySession) return
        repository.setScreenProtectionEnabled(enabled)
        _uiState.update {
            it.copy(
                isScreenProtectionEnabled = enabled,
                statusMessage = if (enabled) {
                    "Screen protection (FLAG_SECURE) enabled."
                } else {
                    "Screen protection off for live presentation."
                }
            )
        }
    }

    /**
     * Toggles Calculator launcher & lock-screen disguise. Allowed only when unlocked in the
     * primary vault (`!isDecoySession`) with a primary PIN already configured.
     */
    fun setCalculatorDisguiseEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (!state.isUnlocked || state.isDecoySession) return
        if (!state.isPinConfigured) {
            _uiState.update {
                it.copy(errorMessage = "Configure a Vault PIN before enabling Calculator Disguise.")
            }
            return
        }
        val manager = launcherDisguiseManager
        if (manager == null) {
            _uiState.update {
                it.copy(errorMessage = "Calculator disguise manager is unavailable.")
            }
            return
        }
        manager.setCalculatorDisguiseEnabled(enabled)
        _uiState.update {
            it.copy(
                isCalculatorDisguiseEnabled = enabled,
                errorMessage = null,
                statusMessage = if (enabled) {
                    "Calculator disguise enabled. Enter PIN and tap = to unlock."
                } else {
                    "Calculator disguise disabled. Vault launcher restored."
                }
            )
        }
    }

    /**
     * Enables or disables automatic silent front-camera capture after every 3 consecutive failed
     * PIN attempts. Allowed only when unlocked in the primary vault (`!isDecoySession`).
     */
    fun setIntruderSnapEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (!state.isUnlocked || state.isDecoySession) return
        repository.setIntruderSnapEnabled(enabled)
        _uiState.update {
            it.copy(
                isIntruderSnapEnabled = enabled,
                statusMessage = if (enabled) {
                    "Intruder selfie enabled (captures after 3 failed PINs)."
                } else {
                    "Intruder selfie disabled."
                }
            )
        }
    }

    /**
     * Clears [VaultUiState.pendingIntruderCaptureLogId] after the Activity dispatches or skips capture.
     */
    fun consumePendingIntruderCapture() {
        _uiState.update { it.copy(pendingIntruderCaptureLogId = null) }
    }

    /**
     * Encrypts captured intruder JPEG bytes directly into the primary vault (`isDecoy = false`) and
     * links the resulting file ID to [logId], degrading silently if storage fails.
     */
    fun onIntruderPhotoCaptured(logId: Long, jpegBytes: ByteArray) {
        _uiState.update { state ->
            if (state.pendingIntruderCaptureLogId == logId) {
                state.copy(pendingIntruderCaptureLogId = null)
            } else {
                state
            }
        }
        viewModelScope.launch {
            try {
                repository.attachIntruderPhotoToLog(logId, jpegBytes)
            } catch (e: CancellationException) {
                jpegBytes.fill(0)
                throw e
            } catch (_: Throwable) {
                jpegBytes.fill(0)
            }
        }
    }

    /**
     * Deletes all recorded entries from the break-in audit log while keeping captured vault files
     * untouched. Allowed only when unlocked in primary mode (`!isDecoySession`).
     */
    fun clearBreakInLogs() {
        val state = _uiState.value
        if (!state.isUnlocked || state.isDecoySession) return
        viewModelScope.launch {
            repository.clearBreakInLogs()
            _uiState.update {
                it.copy(statusMessage = "Break-in audit log cleared.")
            }
        }
    }

    /**
     * Opens a primary-vault intruder snap in the zero-leak in-app viewer, or displays a clear
     * status message if the file was already deleted. Allowed only in primary unlocked mode.
     */
    fun openBreakInSnap(vaultFileId: String) {
        val state = _uiState.value
        if (!state.isUnlocked || state.isDecoySession) return
        if (state.files.any { it.id == vaultFileId }) {
            requestOpenDocument(vaultFileId)
            return
        }
        viewModelScope.launch {
            val existing = repository.getVaultFilesSnapshot(isDecoy = false)
                .firstOrNull { it.id == vaultFileId }
            if (existing != null) {
                requestOpenDocument(existing.id)
            } else {
                _uiState.update {
                    it.copy(statusMessage = "Intruder snapshot file was already deleted from vault.")
                }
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
        viewerLoadJob?.cancel()
        viewerLoadJob = null
        clearGridPreviewCaches()
        pendingExportPassphrase?.fill('\u0000')
        pendingExportPassphrase = null
        cooldownTickerJob?.cancel()
        cooldownTickerJob = null
        _uiState.update {
            it.copy(
                isUnlocked = false,
                isDecoySession = false,
                isPinEntryMode = false,
                enteredPin = "",
                isVerifyingPin = false,
                openPinSettingsRequested = false,
                decoySessionFolders = emptyList(),
                searchQuery = "",
                selectedFolder = null,
                noteEditorState = null,
                isImporting = false,
                isRestoring = false,
                isBackingUp = false,
                isRestoringBackup = false,
                activeFileId = null,
                isLoadingPreview = false,
                loadingPreviewDocument = null,
                activeViewerContent = null,
                errorMessage = null,
                statusMessage = null,
                pendingViewUri = null,
                pendingViewMimeType = null,
                pendingMediaDeleteUri = null,
                pendingMediaDeleteName = null,
                pendingRestoreDocument = null,
                pendingBackupExportFileName = null,
                pendingBackupImportPicker = false,
                pendingBackupImportUri = null,
                pendingIntruderCaptureLogId = null,
                trashedFiles = emptyList(),
                showPrivateCamera = false,
                isCapturingPrivatePhoto = false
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
            val (configured, decoyConfigured, failedAttempts, remainingMs) = withContext(ioDispatcher) {
                listOf(
                    manager.isPinConfigured(),
                    manager.isDecoyPinConfigured(),
                    manager.getFailedAttempts(),
                    manager.getCooldownRemainingMillis()
                )
            }.let { vals ->
                Tuple4(
                    vals[0] as Boolean,
                    vals[1] as Boolean,
                    vals[2] as Int,
                    vals[3] as Long
                )
            }
            val remainingSeconds = if (remainingMs > 0L) millisToWholeSeconds(remainingMs) else 0
            _uiState.update {
                it.copy(
                    isPinConfigured = configured,
                    isDecoyPinConfigured = decoyConfigured,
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

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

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
                    val updatedError = if (!state.isCalculatorDisguiseEnabled &&
                        (state.isPinEntryMode || state.errorMessage?.startsWith("Too many incorrect PIN attempts") == true)
                    ) {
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
     * Selects a folder filter (`null` = All, [VaultUiState.NOTES_FILTER_TOKEN] = Notes, or a folder name).
     */
    fun selectFolderFilter(folder: String?) {
        val normalized = folder?.trim()?.takeIf { it.isNotEmpty() }
        _uiState.update { it.copy(selectedFolder = normalized) }
    }

    /**
     * Toggles between List View and 2-Column Grid View on Home.
     */
    fun toggleViewMode() {
        setGridView(!_uiState.value.isGridView)
    }

    /**
     * Enables or disables 2-Column Grid View on Home, persisting preference and immediately
     * clearing in-memory thumbnail/preview caches when switching back to List View.
     */
    fun setGridView(enabled: Boolean) {
        repository.setGridViewEnabled(enabled)
        if (!enabled) {
            clearGridPreviewCaches()
        }
        _uiState.update { it.copy(isGridView = enabled) }
    }

    /**
     * Decrypts [document] in RAM on [ioDispatcher] to populate zero-leak grid thumbnails (images
     * and first-page PDFs bounded to 360px) or short encrypted-note snippets when Grid View is
     * active and the vault is unlocked. Never persists thumbnails to `cacheDir` or external storage.
     */
    fun requestGridThumbnail(document: VaultFileEntity) {
        val state = _uiState.value
        if (!state.isUnlocked || !state.isGridView) return

        val isNote = document.isNote
        val isImage = !isNote && document.mimeType.startsWith("image/", ignoreCase = true)
        val isPdf = !isNote && document.mimeType.equals("application/pdf", ignoreCase = true)
        if (!isNote && !isImage && !isPdf) return

        val alreadyCached = if (isNote) {
            document.id in state.gridNotePreviews
        } else {
            document.id in state.gridThumbnails
        }
        if (alreadyCached || thumbnailJobs[document.id]?.isActive == true) return

        val isDecoySession = state.isDecoySession
        val launchedJob = viewModelScope.launch {
            try {
                if (isNote) {
                    val snippet = withContext(ioDispatcher) {
                        val decrypted = repository.readDecryptedBytes(document.id, isDecoy = isDecoySession)
                        try {
                            decrypted.toString(Charsets.UTF_8)
                                .replace(Regex("\\s+"), " ")
                                .trim()
                                .take(180)
                        } finally {
                            decrypted.fill(0)
                        }
                    }
                    _uiState.update { current ->
                        if (!current.isUnlocked || !current.isGridView || current.isDecoySession != isDecoySession) {
                            current
                        } else {
                            current.copy(gridNotePreviews = current.gridNotePreviews + (document.id to snippet))
                        }
                    }
                } else {
                    val thumbnail = withContext(ioDispatcher) {
                        val decrypted = repository.readDecryptedBytes(document.id, isDecoy = isDecoySession)
                        try {
                            if (isImage) {
                                MediaDecodeOptimizer.decodeGridThumbnail(
                                    decrypted,
                                    MediaDecodeOptimizer.DEFAULT_GRID_THUMBNAIL_PX
                                )
                            } else {
                                pdfThumbnailRenderer(
                                    repository.applicationContext(),
                                    decrypted,
                                    MediaDecodeOptimizer.DEFAULT_GRID_THUMBNAIL_PX
                                )
                            }
                        } finally {
                            decrypted.fill(0)
                        }
                    }
                    if (thumbnail != null) {
                        _uiState.update { current ->
                            if (!current.isUnlocked || !current.isGridView || current.isDecoySession != isDecoySession) {
                                current
                            } else {
                                current.copy(gridThumbnails = current.gridThumbnails + (document.id to thumbnail))
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Grid thumbnails degrade cleanly to type placeholders when undecodable.
            } finally {
                val currentJob = coroutineContext[Job]
                if (thumbnailJobs[document.id] === currentJob) {
                    thumbnailJobs.remove(document.id)
                }
            }
        }
        if (launchedJob.isActive) {
            thumbnailJobs[document.id] = launchedJob
        }
    }

    private fun clearGridPreviewCaches() {
        thumbnailJobs.values.forEach { it.cancel() }
        thumbnailJobs.clear()
        _uiState.update {
            it.copy(
                gridThumbnails = emptyMap(),
                gridNotePreviews = emptyMap()
            )
        }
    }

    private fun evictGridPreview(documentId: String) {
        thumbnailJobs.remove(documentId)?.cancel()
        _uiState.update { state ->
            state.copy(
                gridThumbnails = state.gridThumbnails - documentId,
                gridNotePreviews = state.gridNotePreviews - documentId
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        thumbnailJobs.values.forEach { it.cancel() }
        thumbnailJobs.clear()
    }

    /**
     * Creates a persistent empty vault folder without modifying any existing file rows.
     */
    fun createFolder(folderName: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before creating folders.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.createFolder(folderName, isDecoy = isDecoySession)
            result.fold(
                onSuccess = { createdName ->
                    _uiState.update { state ->
                        val nextDecoyFolders = if (isDecoySession) {
                            (state.decoySessionFolders + createdName).distinct()
                        } else {
                            state.decoySessionFolders
                        }
                        state.copy(
                            decoySessionFolders = nextDecoyFolders,
                            statusMessage = "Created folder \"$createdName\"."
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to create folder.")
                    }
                }
            )
        }
    }

    /**
     * Renames an existing folder across persisted folders and active file items cleanly.
     */
    fun renameFolder(oldName: String, newName: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before renaming folders.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.renameFolder(oldName, newName, isDecoy = isDecoySession)
            result.fold(
                onSuccess = { renamedName ->
                    _uiState.update { state ->
                        val nextDecoyFolders = if (isDecoySession) {
                            (state.decoySessionFolders.filterNot { it == oldName } + renamedName).distinct()
                        } else {
                            state.decoySessionFolders
                        }
                        val nextSelected = if (state.selectedFolder == oldName) {
                            renamedName
                        } else {
                            state.selectedFolder
                        }
                        state.copy(
                            decoySessionFolders = nextDecoyFolders,
                            selectedFolder = nextSelected,
                            statusMessage = "Renamed folder to \"$renamedName\"."
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to rename folder.")
                    }
                }
            )
        }
    }

    /**
     * Removes a folder while keeping any encrypted files inside it safe in the vault.
     */
    fun deleteFolder(folderName: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before deleting folders.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.deleteFolder(folderName, isDecoy = isDecoySession)
            result.fold(
                onSuccess = {
                    _uiState.update { state ->
                        val nextDecoyFolders = if (isDecoySession) {
                            state.decoySessionFolders.filterNot { it == folderName }
                        } else {
                            state.decoySessionFolders
                        }
                        val nextSelected = if (state.selectedFolder == folderName) {
                            null
                        } else {
                            state.selectedFolder
                        }
                        state.copy(
                            decoySessionFolders = nextDecoyFolders,
                            selectedFolder = nextSelected,
                            statusMessage = "Removed folder \"$folderName\". Items remain safe in vault."
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to delete folder.")
                    }
                }
            )
        }
    }

    /**
     * Assigns or clears ([folderName] == `null`) the vault folder for [documentId].
     */
    fun updateItemFolder(documentId: String, folderName: String?) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before organizing folders.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.updateItemFolder(documentId, folderName, isDecoy = isDecoySession)
            result.fold(
                onSuccess = { assignedFolder ->
                    _uiState.update { state ->
                        val refreshedViewer = (state.activeViewerContent as? VaultViewerContent.TextContent)
                            ?.takeIf { it.document.id == documentId }
                            ?.let { current ->
                                current.copy(document = current.document.copy(folderName = assignedFolder))
                            }
                            ?: state.activeViewerContent
                        state.copy(
                            activeViewerContent = refreshedViewer,
                            statusMessage = if (assignedFolder != null) {
                                "Moved item to \"$assignedFolder\"."
                            } else {
                                "Removed item from folder."
                            }
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to update folder.")
                    }
                }
            )
        }
    }

    /**
     * Opens [NoteEditorDialog] for composing a new AES-256-GCM encrypted private note.
     */
    fun openNewNoteEditor(defaultFolder: String? = _uiState.value.selectedFolder) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before creating notes.")
            }
            return
        }
        val initialFolder = defaultFolder
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !VaultUiState.isVirtualFilterToken(it) }
        _uiState.update {
            it.copy(
                noteEditorState = NoteEditorState(folderName = initialFolder),
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    /**
     * Decrypts an existing private note [documentId] into memory and opens [NoteEditorDialog] for editing.
     */
    fun openEditNoteEditor(documentId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before editing notes.")
            }
            return
        }
        val target = _uiState.value.files.firstOrNull { it.id == documentId }
        if (target == null || !target.isNote) {
            _uiState.update {
                it.copy(errorMessage = "Encrypted note not found in vault.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            try {
                val decodedBody = withContext(ioDispatcher) {
                    val raw = repository.decryptDocumentBytes(documentId, isDecoy = isDecoySession)
                    try {
                        raw.toString(Charsets.UTF_8)
                    } finally {
                        raw.fill(0)
                    }
                }
                _uiState.update { state ->
                    if (!state.isUnlocked) {
                        state
                    } else {
                        state.copy(
                            noteEditorState = NoteEditorState(
                                documentId = target.id,
                                title = target.originalName,
                                body = decodedBody,
                                folderName = target.folderName
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.message ?: "Failed to decrypt private note.")
                }
            }
        }
    }

    /**
     * Closes the active note editor dialog and discards unsaved draft state.
     */
    fun closeNoteEditor() {
        _uiState.update { it.copy(noteEditorState = null) }
    }

    /**
     * Encrypts and saves a new or edited private note cleanly without touching `cacheDir`.
     */
    fun saveNote(
        title: String,
        content: String,
        folderName: String? = null,
        documentId: String? = _uiState.value.noteEditorState?.documentId
    ) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(
                    noteEditorState = null,
                    errorMessage = "Vault is locked. Authenticate before saving notes."
                )
            }
            return
        }
        if (title.trim().isEmpty()) {
            _uiState.update {
                it.copy(errorMessage = "Note title must not be empty.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        val safeFolderName = folderName
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !VaultUiState.isVirtualFilterToken(it) }
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    noteEditorState = state.noteEditorState?.copy(isSaving = true),
                    errorMessage = null,
                    statusMessage = null
                )
            }
            val result = if (documentId != null) {
                repository.updateEncryptedNote(documentId, title, content, safeFolderName, isDecoy = isDecoySession)
            } else {
                repository.createEncryptedNote(title, content, safeFolderName, isDecoy = isDecoySession)
            }
            result.fold(
                onSuccess = { savedEntity ->
                    val contentBytes = content.toByteArray(Charsets.UTF_8)
                    val refreshedText = try {
                        decodeTextPreview(contentBytes)
                    } finally {
                        contentBytes.fill(0)
                    }
                    _uiState.update { state ->
                        val activeViewer = state.activeViewerContent
                        val nextViewer = if (
                            documentId != null &&
                            activeViewer != null &&
                            activeViewer.document.id == savedEntity.id
                        ) {
                            VaultViewerContent.TextContent(
                                document = savedEntity,
                                text = refreshedText.text,
                                lineCount = refreshedText.lineCount,
                                isTruncated = refreshedText.isTruncated
                            )
                        } else {
                            activeViewer
                        }
                        state.copy(
                            noteEditorState = null,
                            activeViewerContent = nextViewer,
                            gridNotePreviews = state.gridNotePreviews - savedEntity.id,
                            statusMessage = if (documentId != null) {
                                "Updated encrypted note \"${savedEntity.originalName}\"."
                            } else {
                                "Saved encrypted note \"${savedEntity.originalName}\"."
                            }
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            noteEditorState = state.noteEditorState?.copy(isSaving = false),
                            errorMessage = error.message ?: "Failed to save encrypted note."
                        )
                    }
                }
            )
        }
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

        val currentState = _uiState.value
        val isDecoySession = currentState.isDecoySession
        val inheritedFolder = currentState.selectedFolder
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !VaultUiState.isVirtualFilterToken(it) }
        viewModelScope.launch {
            _uiState.update {
                it.copy(isImporting = true, errorMessage = null, statusMessage = null)
            }
            try {
                val result = repository.importDocument(uri, isDecoy = isDecoySession, folderName = inheritedFolder)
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

        val isDecoySession = _uiState.value.isDecoySession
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
                val result = repository.exportDecryptedToUri(documentId, destinationUri, isDecoy = isDecoySession)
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

        val isDecoySession = _uiState.value.isDecoySession
        val previousViewer = _uiState.value.activeViewerContent
        viewerLoadJob?.cancel()
        _uiState.update {
            it.copy(
                activeFileId = fileId,
                isLoadingPreview = true,
                loadingPreviewDocument = targetEntity,
                activeViewerContent = null,
                errorMessage = null,
                statusMessage = null
            )
        }
        previousViewer?.dispose()

        viewerLoadJob = viewModelScope.launch {
            try {
                val viewerContent: VaultViewerContent = when (
                    val format = classifyViewerFormat(targetEntity.mimeType, targetEntity.originalName)
                ) {
                    VaultViewerFormat.IMAGE -> {
                        val bytes = repository.decryptDocumentBytes(fileId, isDecoy = isDecoySession)
                        VaultViewerContent.ImageContent(targetEntity, bytes)
                    }
                    VaultViewerFormat.PDF -> {
                        val session = repository.openEphemeralPdf(fileId, isDecoy = isDecoySession)
                        VaultViewerContent.PdfContent(targetEntity, session)
                    }
                    VaultViewerFormat.TEXT -> {
                        val bytes = repository.decryptDocumentBytes(fileId, isDecoy = isDecoySession)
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
                        val bytes = repository.decryptDocumentBytes(fileId, isDecoy = isDecoySession)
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
                        isLoadingPreview = false,
                        loadingPreviewDocument = null,
                        activeViewerContent = viewerContent
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(
                        activeFileId = null,
                        isLoadingPreview = false,
                        loadingPreviewDocument = null
                    )
                }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        activeFileId = null,
                        isLoadingPreview = false,
                        loadingPreviewDocument = null,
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
        viewerLoadJob?.cancel()
        viewerLoadJob = null
        val currentViewer = _uiState.value.activeViewerContent
        _uiState.update {
            it.copy(
                activeFileId = null,
                isLoadingPreview = false,
                loadingPreviewDocument = null,
                activeViewerContent = null
            )
        }
        currentViewer?.dispose()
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

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update {
                it.copy(activeFileId = fileId, errorMessage = null, statusMessage = null)
            }
            val result = repository.prepareTempDecryptedUri(fileId, isDecoy = isDecoySession)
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

        val isDecoySession = _uiState.value.isDecoySession
        val targetName = _uiState.value.files.firstOrNull { it.id == fileId }?.originalName
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.deleteVaultFile(fileId, isDecoy = isDecoySession)
            result.fold(
                onSuccess = {
                    evictGridPreview(fileId)
                    val label = targetName?.let { "\"$it\"" } ?: "Document"
                    _uiState.update {
                        it.copy(statusMessage = "Moved $label to Recycle Bin (30-day retention).")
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
     * Restores [fileId] from the Recycle Bin back into active vault items, strictly scoped to the
     * active session mode (`isDecoySession`).
     */
    fun restoreTrashedFile(fileId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before restoring items.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.restoreFromTrash(fileId, isDecoy = isDecoySession)
            result.fold(
                onSuccess = { restored ->
                    _uiState.update {
                        it.copy(statusMessage = "Restored \"${restored.originalName}\" from Recycle Bin.")
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to restore item from Recycle Bin.")
                    }
                }
            )
        }
    }

    /**
     * Permanently destroys the encrypted blob and metadata for trashed item [fileId] inside the
     * active session mode (`isDecoySession`).
     */
    fun permanentlyDeleteTrashedFile(fileId: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before deleting items.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        val targetName = _uiState.value.trashedFiles.firstOrNull { it.id == fileId }?.originalName
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.permanentlyDeleteFile(fileId, isDecoy = isDecoySession)
            result.fold(
                onSuccess = {
                    val label = targetName?.let { "\"$it\"" } ?: "Item"
                    _uiState.update {
                        it.copy(statusMessage = "Permanently deleted $label.")
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to permanently delete item.")
                    }
                }
            )
        }
    }

    /**
     * Permanently empties all trashed items in the active session mode (`isDecoySession`).
     */
    fun emptyTrash() {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before emptying Recycle Bin.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
            val result = repository.emptyTrash(isDecoy = isDecoySession)
            result.fold(
                onSuccess = { deletedCount ->
                    val message = if (deletedCount == 0) {
                        "Recycle Bin is already empty."
                    } else {
                        "Permanently removed $deletedCount item${if (deletedCount == 1) "" else "s"} from Recycle Bin."
                    }
                    _uiState.update { it.copy(statusMessage = message) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(errorMessage = error.message ?: "Failed to empty Recycle Bin.")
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
     * Validates a backup passphrase (min 6 characters) and triggers the SAF save picker for
     * exporting an encrypted `.gbox` archive.
     */
    fun requestBackupExport(passphrase: String, confirmPassphrase: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before creating a backup.")
            }
            return
        }
        if (passphrase.length < MIN_BACKUP_PASSPHRASE_LENGTH) {
            _uiState.update {
                it.copy(errorMessage = "Backup passphrase must be at least $MIN_BACKUP_PASSPHRASE_LENGTH characters.")
            }
            return
        }
        if (passphrase != confirmPassphrase) {
            _uiState.update {
                it.copy(errorMessage = "Backup passphrase confirmation does not match.")
            }
            return
        }

        pendingExportPassphrase?.fill('\u0000')
        pendingExportPassphrase = passphrase.toCharArray()

        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val defaultName = "goponbox-backup-$stamp.gbox"
        _uiState.update {
            it.copy(
                pendingBackupExportFileName = defaultName,
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    /**
     * Clears [VaultUiState.pendingBackupExportFileName] once the Activity launches the save picker.
     */
    fun consumePendingBackupExportRequest() {
        _uiState.update { it.copy(pendingBackupExportFileName = null) }
    }

    /**
     * Cancels a pending backup export and zeroes any cached passphrase buffer immediately.
     */
    fun cancelBackupExport() {
        pendingExportPassphrase?.fill('\u0000')
        pendingExportPassphrase = null
        _uiState.update { it.copy(pendingBackupExportFileName = null, isBackingUp = false) }
    }

    /**
     * Writes an encrypted `.gbox` backup archive to [destinationUri] and zeroes the passphrase.
     */
    fun completeBackupExport(destinationUri: Uri) {
        val passphrase = pendingExportPassphrase
        pendingExportPassphrase = null
        if (!_uiState.value.isUnlocked || passphrase == null) {
            passphrase?.fill('\u0000')
            _uiState.update {
                it.copy(errorMessage = "Backup export cancelled or vault locked.")
            }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBackingUp = true, errorMessage = null, statusMessage = null)
            }
            try {
                val result = withContext(ioDispatcher) {
                    val out = repository.openOutputStream(destinationUri)
                        ?: throw FileNotFoundException("Unable to open backup destination URI: $destinationUri")
                    out.use { stream ->
                        backupManager.exportBackup(passphrase, stream, isDecoy = isDecoySession)
                    }
                }
                _uiState.update {
                    it.copy(
                        isBackingUp = false,
                        statusMessage = "Exported ${result.exportedCount} file${if (result.exportedCount == 1) "" else "s"} to encrypted .gbox backup."
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isBackingUp = false) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBackingUp = false,
                        errorMessage = t.message ?: "Failed to export .gbox backup."
                    )
                }
            } finally {
                passphrase.fill('\u0000')
            }
        }
    }

    /**
     * Triggers the SAF document picker to choose an existing `.gbox` backup file for import.
     */
    fun requestBackupImportPicker() {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(errorMessage = "Vault is locked. Authenticate before importing a backup.")
            }
            return
        }
        _uiState.update {
            it.copy(
                pendingBackupImportPicker = true,
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    /**
     * Clears [VaultUiState.pendingBackupImportPicker] once the Activity opens the file picker.
     */
    fun consumePendingBackupImportPicker() {
        _uiState.update { it.copy(pendingBackupImportPicker = false) }
    }

    /**
     * Records a user-selected `.gbox` URI so the UI prompts for its backup passphrase.
     */
    fun onBackupImportUriSelected(selectedUri: Uri?) {
        if (selectedUri == null || !_uiState.value.isUnlocked) return
        _uiState.update {
            it.copy(
                pendingBackupImportUri = selectedUri,
                errorMessage = null,
                statusMessage = null
            )
        }
    }

    /**
     * Dismisses the backup passphrase prompt and clears the pending import URI.
     */
    fun cancelBackupImport() {
        _uiState.update {
            it.copy(
                pendingBackupImportUri = null,
                pendingBackupImportPicker = false,
                isRestoringBackup = false,
                errorMessage = null
            )
        }
    }

    /**
     * Decrypts the selected `.gbox` backup using [passphrase] and restores its files into the vault.
     */
    fun confirmBackupImport(passphrase: String) {
        if (!_uiState.value.isUnlocked) {
            _uiState.update {
                it.copy(
                    pendingBackupImportUri = null,
                    errorMessage = "Vault is locked. Authenticate before importing a backup."
                )
            }
            return
        }
        val sourceUri = _uiState.value.pendingBackupImportUri ?: run {
            _uiState.update { it.copy(errorMessage = "No .gbox backup file selected.") }
            return
        }
        if (passphrase.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter the backup passphrase.") }
            return
        }

        val isDecoySession = _uiState.value.isDecoySession
        val passChars = passphrase.toCharArray()
        viewModelScope.launch {
            _uiState.update {
                it.copy(isRestoringBackup = true, errorMessage = null, statusMessage = null)
            }
            try {
                val result = withContext(ioDispatcher) {
                    val input = repository.openInputStream(sourceUri)
                        ?: throw FileNotFoundException("Unable to read backup file URI: $sourceUri")
                    input.use { stream ->
                        backupManager.importBackup(passChars, stream, isDecoy = isDecoySession)
                    }
                }
                val summary = when {
                    result.importedCount == 0 && result.skippedCount == 0 ->
                        "Backup archive was empty (0 files)."
                    result.importedCount == 0 ->
                        "All ${result.skippedCount} file${if (result.skippedCount == 1) "" else "s"} from backup already exist in vault."
                    result.skippedCount > 0 ->
                        "Restored ${result.importedCount} file${if (result.importedCount == 1) "" else "s"} from encrypted backup (${result.skippedCount} duplicate${if (result.skippedCount == 1) "" else "s"} skipped)."
                    else ->
                        "Restored ${result.importedCount} file${if (result.importedCount == 1) "" else "s"} from encrypted backup"
                }
                _uiState.update {
                    it.copy(
                        isRestoringBackup = false,
                        pendingBackupImportUri = null,
                        statusMessage = summary
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isRestoringBackup = false) }
                throw e
            } catch (e: InvalidBackupPassphraseException) {
                _uiState.update {
                    it.copy(
                        isRestoringBackup = false,
                        errorMessage = e.message ?: "Incorrect backup passphrase."
                    )
                }
            } catch (e: CorruptedBackupException) {
                _uiState.update {
                    it.copy(
                        isRestoringBackup = false,
                        pendingBackupImportUri = null,
                        errorMessage = e.message ?: "Backup file is corrupted or invalid."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRestoringBackup = false,
                        pendingBackupImportUri = null,
                        errorMessage = t.message ?: "Failed to import .gbox backup."
                    )
                }
            } finally {
                passChars.fill('\u0000')
            }
        }
    }

    /**
     * Surfaces an operational or viewer dispatch error cleanly in UI state.
     */
    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    /**
     * Opens the in-app zero-gallery Private Camera overlay if the vault is currently unlocked.
     */
    fun openPrivateCamera() {
        if (!_uiState.value.isUnlocked) return
        _uiState.update {
            it.copy(
                showPrivateCamera = true,
                isCapturingPrivatePhoto = false,
                errorMessage = null
            )
        }
    }

    /**
     * Closes the in-app zero-gallery Private Camera overlay cleanly.
     */
    fun closePrivateCamera() {
        _uiState.update {
            it.copy(
                showPrivateCamera = false,
                isCapturingPrivatePhoto = false
            )
        }
    }

    /**
     * Encrypts [jpegBytes] directly into `filesDir/vault_blobs` without writing plaintext files
     * to `cacheDir` or external storage, inheriting any active non-special folder filter and
     * isolating primary vs decoy captures. Zeroes [jpegBytes] in `finally`.
     */
    fun saveCapturedPrivatePhoto(jpegBytes: ByteArray) {
        val state = _uiState.value
        if (!state.isUnlocked) {
            jpegBytes.fill(0)
            _uiState.update {
                it.copy(
                    showPrivateCamera = false,
                    isCapturingPrivatePhoto = false,
                    errorMessage = "Vault is locked. Authenticate before capturing private photos."
                )
            }
            return
        }
        if (jpegBytes.isEmpty()) {
            _uiState.update {
                it.copy(
                    isCapturingPrivatePhoto = false,
                    errorMessage = "Captured photo frame was empty."
                )
            }
            return
        }

        val inheritedFolder = state.selectedFolder
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !VaultUiState.isVirtualFilterToken(it) }
        val isDecoySession = state.isDecoySession
        val fileName = PrivateCameraCapture.createTimestampedFileName()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCapturingPrivatePhoto = true,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val saved = repository.importDecryptedBytes(
                    originalName = fileName,
                    mimeType = PrivateCameraCapture.JPEG_MIME_TYPE,
                    payload = jpegBytes,
                    folderName = inheritedFolder,
                    isNote = false,
                    isDecoy = isDecoySession
                )
                _uiState.update {
                    it.copy(
                        showPrivateCamera = false,
                        isCapturingPrivatePhoto = false,
                        statusMessage = "Captured and encrypted \"${saved.originalName}\" in vault."
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isCapturingPrivatePhoto = false) }
                throw e
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isCapturingPrivatePhoto = false,
                        errorMessage = t.message ?: "Failed to encrypt captured photo."
                    )
                }
            } finally {
                jpegBytes.fill(0)
            }
        }
    }

    /**
     * Surfaces an external viewer dispatch error cleanly in UI state.
     */
    fun reportViewerError(message: String) {
        reportError(message)
    }

    private suspend fun recordFailedAttemptAndMaybeQueueSnap(
        consecutiveFailures: Int,
        triggeredLockout: Boolean,
        cooldownSeconds: Int,
        errorMessage: String?
    ) {
        val recordedLogId = try {
            repository.recordFailedPinAttempt(
                consecutiveFailures = consecutiveFailures,
                triggeredLockout = triggeredLockout
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        val shouldCaptureSnap = recordedLogId != null &&
            _uiState.value.isIntruderSnapEnabled &&
            consecutiveFailures >= INTRUDER_SNAP_FAILURE_INTERVAL &&
            consecutiveFailures % INTRUDER_SNAP_FAILURE_INTERVAL == 0

        _uiState.update { state ->
            state.copy(
                isUnlocked = false,
                pinFailedAttempts = consecutiveFailures,
                pinCooldownRemainingSeconds = cooldownSeconds,
                errorMessage = errorMessage,
                pendingIntruderCaptureLogId = if (shouldCaptureSnap) {
                    recordedLogId
                } else {
                    state.pendingIntruderCaptureLogId
                }
            )
        }
        if (cooldownSeconds > 0) {
            startCooldownTicker()
        }
    }

    private fun millisToWholeSeconds(millis: Long): Int {
        return ((millis + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    private fun cooldownMessage(seconds: Int): String {
        return "Too many incorrect PIN attempts. Wait ${seconds}s or unlock with biometrics."
    }

    companion object {
        const val MIN_BACKUP_PASSPHRASE_LENGTH = 6
        const val INTRUDER_SNAP_FAILURE_INTERVAL = 3
        const val MANUAL_DELETE_STATUS =
            "Encrypted in vault. Original file could not be removed automatically — delete it manually if desired."

        fun provideFactory(
            repository: VaultRepository,
            biometricAuthManager: BiometricAuthManager = BiometricAuthManager(),
            pinSecurityManager: PinSecurityManager? = null,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
            backupManager: VaultBackupManager = VaultBackupManager(repository, ioDispatcher),
            launcherDisguiseManager: LauncherDisguiseManager? = null,
            pdfThumbnailRenderer: (Context, ByteArray, Int) -> Bitmap? =
                MediaDecodeOptimizer::renderPdfFirstPageThumbnail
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
                        ioDispatcher = ioDispatcher,
                        backupManager = backupManager,
                        launcherDisguiseManager = launcherDisguiseManager,
                        pdfThumbnailRenderer = pdfThumbnailRenderer
                    ) as T
                }
            }
        }
    }
}
