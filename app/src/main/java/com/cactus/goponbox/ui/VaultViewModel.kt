package com.cactus.goponbox.ui

import android.net.Uri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.BiometricAuthManager
import com.cactus.goponbox.security.BiometricAuthResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * MVVM ViewModel coordinating vault lock state, biometric authentication, SAF document import,
 * temp decryption for external viewing, search filtering, and secure temp cache cleanup.
 */
class VaultViewModel(
    private val repository: VaultRepository,
    private val biometricAuthManager: BiometricAuthManager = BiometricAuthManager()
) : ViewModel() {

    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeVaultFiles().collect { files ->
                _uiState.update { it.copy(files = files) }
            }
        }
    }

    /**
     * Triggers the hardware-backed biometric prompt via [BiometricAuthManager].
     */
    fun authenticate(activity: FragmentActivity) {
        clearMessages()
        biometricAuthManager.authenticate(activity) { result ->
            when (result) {
                is BiometricAuthResult.Authenticated -> onAuthenticationSucceeded()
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
     * Unlocks the vault UI after cryptographic/biometric authentication succeeds.
     */
    fun onAuthenticationSucceeded() {
        _uiState.update {
            it.copy(
                isUnlocked = true,
                errorMessage = null
            )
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
     * Locks the vault immediately, clears pending viewer intents, and wipes `decrypted_temp`.
     */
    fun lockVault() {
        _uiState.update {
            it.copy(
                isUnlocked = false,
                isImporting = false,
                activeFileId = null,
                pendingViewUri = null,
                pendingViewMimeType = null
            )
        }
        viewModelScope.launch {
            repository.clearTempDecryptedFiles()
        }
    }

    /**
     * Updates the active search filter applied to [VaultUiState.filteredFiles].
     */
    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    /**
     * Imports and AES-256-GCM encrypts a user-selected SAF document [uri] when unlocked.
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
                val result = repository.importFromUri(uri)
                result.fold(
                    onSuccess = { entity ->
                        _uiState.update {
                            it.copy(
                                isImporting = false,
                                statusMessage = "Encrypted and stored \"${entity.originalName}\"."
                            )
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
     * Decrypts the vault item matching [fileId] into `decrypted_temp` and exposes a pending
     * `FileProvider` URI for the Activity to launch `Intent.ACTION_VIEW`.
     */
    fun requestOpenDocument(fileId: String) {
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

    companion object {
        fun provideFactory(
            repository: VaultRepository,
            biometricAuthManager: BiometricAuthManager = BiometricAuthManager()
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(VaultViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return VaultViewModel(repository, biometricAuthManager) as T
                }
            }
        }
    }
}

