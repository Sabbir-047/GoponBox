package com.cactus.goponbox.ui

import android.graphics.Bitmap
import android.net.Uri
import com.cactus.goponbox.data.db.BreakInLogEntity
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.VaultRepository
import java.util.Locale

/**
 * Transient state backing [NoteEditorDialog] while creating or editing an encrypted private note.
 */
data class NoteEditorState(
    val documentId: String? = null,
    val title: String = "",
    val body: String = "",
    val folderName: String? = null,
    val isSaving: Boolean = false
)

data class VaultCategoryOverview(
    val token: String,
    val label: String,
    val itemCount: Int
)

data class VaultFolderOverview(
    val name: String,
    val itemCount: Int
)

/**
 * Immutable UI state for the গোপনবক্স (GoponBox) vault screen.
 */
data class VaultUiState(
    val isUnlocked: Boolean = false,
    val isPinConfigured: Boolean = false,
    val isDecoyPinConfigured: Boolean = false,
    val isDecoySession: Boolean = false,
    val isPanicLockEnabled: Boolean = true,
    val isScreenProtectionEnabled: Boolean = true,
    val isCalculatorDisguiseEnabled: Boolean = false,
    val isIntruderSnapEnabled: Boolean = false,
    val breakInLogs: List<BreakInLogEntity> = emptyList(),
    val pendingIntruderCaptureLogId: Long? = null,
    val trashedFiles: List<VaultFileEntity> = emptyList(),
    val isPinEntryMode: Boolean = false,
    val enteredPin: String = "",
    val pinFailedAttempts: Int = 0,
    val pinCooldownRemainingSeconds: Int = 0,
    val isVerifyingPin: Boolean = false,
    val openPinSettingsRequested: Boolean = false,
    val files: List<VaultFileEntity> = emptyList(),
    val folders: List<String> = emptyList(),
    val decoySessionFolders: List<String> = emptyList(),
    val searchQuery: String = "",
    val selectedFolder: String? = null,
    val isGridView: Boolean = false,
    val gridThumbnails: Map<String, Bitmap> = emptyMap(),
    val gridNotePreviews: Map<String, String> = emptyMap(),
    val noteEditorState: NoteEditorState? = null,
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
    val isLoadingPreview: Boolean = false,
    val loadingPreviewDocument: VaultFileEntity? = null,
    val activeViewerContent: VaultViewerContent? = null,
    val isBackingUp: Boolean = false,
    val isRestoringBackup: Boolean = false,
    val pendingBackupExportFileName: String? = null,
    val pendingBackupImportPicker: Boolean = false,
    val pendingBackupImportUri: Uri? = null,
    val showPrivateCamera: Boolean = false,
    val isCapturingPrivatePhoto: Boolean = false
) {
    /**
     * Sorted distinct folder labels across persisted empty folders and vault items.
     */
    val availableFolders: List<String>
        get() = (
            (if (isDecoySession) decoySessionFolders else emptyList()) +
                folders +
                files.mapNotNull { it.folderName?.trim()?.takeIf(String::isNotEmpty) }
            )
            .distinct()
            .sortedBy { it.lowercase(Locale.US) }

    val isShowingCategoryOverview: Boolean
        get() = selectedFolder == null && searchQuery.isBlank()

    val categoryOverviews: List<VaultCategoryOverview>
        get() = listOf(
            VaultCategoryOverview(
                token = IMAGES_FILTER_TOKEN,
                label = "Images",
                itemCount = files.count(::matchesImagesFilter)
            ),
            VaultCategoryOverview(
                token = VIDEOS_FILTER_TOKEN,
                label = "Videos",
                itemCount = files.count(::matchesVideosFilter)
            ),
            VaultCategoryOverview(
                token = AUDIO_FILTER_TOKEN,
                label = "Audio",
                itemCount = files.count(::matchesAudioFilter)
            ),
            VaultCategoryOverview(
                token = DOCUMENTS_FILTER_TOKEN,
                label = "Documents",
                itemCount = files.count(::matchesDocumentsFilter)
            ),
            VaultCategoryOverview(
                token = NOTES_FILTER_TOKEN,
                label = "Notes",
                itemCount = files.count { it.isNote }
            )
        )

    val folderOverviews: List<VaultFolderOverview>
        get() = availableFolders.map { folder ->
            VaultFolderOverview(
                name = folder,
                itemCount = files.count { it.folderName == folder }
            )
        }

    /**
     * Returns [files] filtered by [selectedFolder] (`null` = All, virtual media/notes tokens,
     * or folder name) and case-insensitively by [searchQuery] across name, MIME type, and folder.
     */
    val filteredFiles: List<VaultFileEntity>
        get() {
            val folderFiltered = when (val folder = selectedFolder) {
                null -> files
                NOTES_FILTER_TOKEN -> files.filter { it.isNote }
                IMAGES_FILTER_TOKEN -> files.filter(::matchesImagesFilter)
                VIDEOS_FILTER_TOKEN -> files.filter(::matchesVideosFilter)
                AUDIO_FILTER_TOKEN -> files.filter(::matchesAudioFilter)
                DOCUMENTS_FILTER_TOKEN -> files.filter(::matchesDocumentsFilter)
                else -> files.filter { it.folderName == folder }
            }
            val trimmed = searchQuery.trim()
            if (trimmed.isEmpty()) return folderFiltered
            return folderFiltered.filter { file ->
                file.originalName.contains(trimmed, ignoreCase = true) ||
                    file.mimeType.contains(trimmed, ignoreCase = true) ||
                    (file.folderName?.contains(trimmed, ignoreCase = true) == true)
            }
        }

    companion object {
        const val NOTES_FILTER_TOKEN = VaultRepository.NOTES_FILTER_TOKEN
        const val IMAGES_FILTER_TOKEN = VaultRepository.IMAGES_FILTER_TOKEN
        const val VIDEOS_FILTER_TOKEN = VaultRepository.VIDEOS_FILTER_TOKEN
        const val AUDIO_FILTER_TOKEN = VaultRepository.AUDIO_FILTER_TOKEN
        const val DOCUMENTS_FILTER_TOKEN = VaultRepository.DOCUMENTS_FILTER_TOKEN

        fun isVirtualFilterToken(token: String?): Boolean = VaultRepository.isVirtualFilterToken(token)

        fun matchesImagesFilter(file: VaultFileEntity): Boolean =
            !file.isNote && file.mimeType.startsWith("image/", ignoreCase = true)

        fun matchesVideosFilter(file: VaultFileEntity): Boolean =
            !file.isNote && file.mimeType.startsWith("video/", ignoreCase = true)

        fun matchesAudioFilter(file: VaultFileEntity): Boolean =
            !file.isNote && file.mimeType.startsWith("audio/", ignoreCase = true)

        fun matchesDocumentsFilter(file: VaultFileEntity): Boolean =
            !file.isNote &&
                !file.mimeType.startsWith("image/", ignoreCase = true) &&
                !file.mimeType.startsWith("video/", ignoreCase = true) &&
                !file.mimeType.startsWith("audio/", ignoreCase = true)
    }
}
