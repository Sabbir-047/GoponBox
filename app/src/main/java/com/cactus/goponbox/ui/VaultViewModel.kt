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
 * MVVM ViewModel coordinating vault lock state, biometric authentication, SAF document import
 * (with best-effort source deletion), decrypted device restore export, search filtering, and
 * secure temp cache cleanup.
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
     * Locks the vault immediately, clears pending viewer/picker intents, and wipes `decrypted_temp`.
     */
    fun lockVault() {
        _uiState.update {
            it.copy(
                isUnlocked = false,
                isImporting = false,
                isRestoring = false,
                activeFileId = null,
                pendingViewUri = null,
                pendingViewMimeType = null,
                pendingMediaDeleteUri = null,
                pendingMediaDeleteName = null,
                pendingRestoreDocument = null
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
        const val MANUAL_DELETE_STATUS =
            "Encrypted in vault. Original file could not be removed automatically — delete it manually if desired."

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
