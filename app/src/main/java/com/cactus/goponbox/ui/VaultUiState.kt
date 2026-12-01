package com.cactus.goponbox.ui

import android.net.Uri
import com.cactus.goponbox.data.db.VaultFileEntity

/**
 * Immutable UI state for the গোপনবক্স (GoponBox) vault screen.
 */
data class VaultUiState(
    val isUnlocked: Boolean = false,
    val isPinConfigured: Boolean = false,
    val isPinEntryMode: Boolean = false,
    val enteredPin: String = "",
    val pinFailedAttempts: Int = 0,
    val pinCooldownRemainingSeconds: Int = 0,
    val isVerifyingPin: Boolean = false,
    val openPinSettingsRequested: Boolean = false,
    val files: List<VaultFileEntity> = emptyList(),
    val searchQuery: String = "",
    val isImporting: Boolean = false,
    val isRestoring: Boolean = false,
    val activeFileId: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val pendingViewUri: Uri? = null,
    val pendingViewMimeType: String? = null,
    val pendingMediaDeleteUri: Uri? = null,
    val pendingMediaDeleteName: String? = null,
    val pendingRestoreDocument: VaultFileEntity? = null,
    val activeViewerContent: VaultViewerContent? = null,
    val isBackingUp: Boolean = false,
    val isRestoringBackup: Boolean = false,
    val pendingBackupExportFileName: String? = null,
    val pendingBackupImportPicker: Boolean = false,
    val pendingBackupImportUri: Uri? = null
) {
    /**
     * Returns [files] filtered case-insensitively by [searchQuery] across name and MIME type.
     */
    val filteredFiles: List<VaultFileEntity>
        get() {
            val trimmed = searchQuery.trim()
            if (trimmed.isEmpty()) return files
            return files.filter { file ->
                file.originalName.contains(trimmed, ignoreCase = true) ||
                    file.mimeType.contains(trimmed, ignoreCase = true)
            }
        }
}
