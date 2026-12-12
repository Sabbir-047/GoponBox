package com.cactus.goponbox.ui

import android.Manifest
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StickyNote2
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cactus.goponbox.R
import com.cactus.goponbox.data.db.BreakInLogEntity
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.security.CalculatorEngine
import com.cactus.goponbox.security.PinSecurityManager
import com.cactus.goponbox.security.PrivateCameraCapture
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Slate950 = Color(0xFF090D16)
private val Slate900 = Color(0xFF111827)
private val Slate800 = Color(0xFF1E293B)
private val Slate700 = Color(0xFF334155)
private val Slate400 = Color(0xFF94A3B8)
private val Slate100 = Color(0xFFF1F5F9)
private val Emerald400 = Color(0xFF34D399)
private val Emerald500 = Color(0xFF10B981)
private val Emerald950 = Color(0xFF052E16)
private val Rose400 = Color(0xFFFB7185)
private val Rose950 = Color(0xFF4C0519)
private val Amber400 = Color(0xFFF59E0B)

private val GoponBoxDarkScheme = darkColorScheme(
    primary = Emerald400,
    onPrimary = Emerald950,
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFA7F3D0),
    background = Slate950,
    onBackground = Slate100,
    surface = Slate900,
    onSurface = Slate100,
    surfaceVariant = Slate800,
    onSurfaceVariant = Slate400,
    outline = Slate700,
    error = Rose400,
    errorContainer = Rose950,
    onErrorContainer = Color(0xFFFFE4E6)
)

@Composable
fun GoponBoxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GoponBoxDarkScheme,
        content = content
    )
}

@Composable
private fun GoponBoxEmblem(
    badgeSize: Dp,
    emblemSize: Dp,
    shape: Shape,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF0B1F1A), Color(0xFF13382E))
                )
            )
            .border(
                width = 1.dp,
                color = Emerald400.copy(alpha = 0.35f),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_goponbox_emblem),
            contentDescription = contentDescription,
            modifier = Modifier.size(emblemSize)
        )
    }
}

@Composable
fun VaultRootScreen(
    uiState: VaultUiState,
    onUnlockClick: () -> Unit,
    onSetPinFromLockClick: () -> Unit = {},
    onTogglePinEntry: (Boolean) -> Unit = {},
    onPinDigit: (Char) -> Unit = {},
    onPinBackspace: () -> Unit = {},
    onPinClear: () -> Unit = {},
    onPinSubmit: () -> Unit = {},
    onSubmitCalculatorPin: (String, (Boolean) -> Unit) -> Unit = { _, onResult -> onResult(false) },
    onSetVaultPin: (String, String) -> Unit = { _, _ -> },
    onRemoveVaultPin: () -> Unit = {},
    onSetDecoyPin: (String, String) -> Unit = { _, _ -> },
    onRemoveDecoyPin: () -> Unit = {},
    onSetPanicLockEnabled: (Boolean) -> Unit = {},
    onSetScreenProtectionEnabled: (Boolean) -> Unit = {},
    onSetCalculatorDisguiseEnabled: (Boolean) -> Unit = {},
    onSetIntruderSnapEnabled: (Boolean) -> Unit = {},
    onViewBreakInSnap: (String) -> Unit = {},
    onClearBreakInLogs: () -> Unit = {},
    onConsumePinSettingsRequest: () -> Unit = {},
    onRequestBackupExport: (String, String) -> Unit = { _, _ -> },
    onRequestBackupImportPicker: () -> Unit = {},
    onConfirmBackupImport: (String) -> Unit = {},
    onCancelBackupImport: () -> Unit = {},
    onLockClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectFolder: (String?) -> Unit = {},
    onToggleViewMode: () -> Unit = {},
    onRequestGridThumbnail: (VaultFileEntity) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onRenameFolder: (String, String) -> Unit = { _, _ -> },
    onDeleteFolder: (String) -> Unit = {},
    onUpdateItemFolder: (String, String?) -> Unit = { _, _ -> },
    onNewNoteClick: () -> Unit = {},
    onEditNoteFromViewer: (String) -> Unit = {},
    onSaveNote: (String, String, String?) -> Unit = { _, _, _ -> },
    onDismissNoteEditor: () -> Unit = {},
    onPrivateCameraClick: () -> Unit = {},
    onDismissPrivateCamera: () -> Unit = {},
    onCapturePrivatePhoto: (ByteArray) -> Unit = {},
    onPrivateCameraError: (String) -> Unit = {},
    onImportClick: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onCloseViewer: () -> Unit = {},
    onOpenDocumentExternally: (String) -> Unit = {},
    onRestoreDocument: (String) -> Unit = {},
    onDeleteDocument: (String) -> Unit,
    onRestoreTrashedFile: (String) -> Unit = {},
    onPermanentlyDeleteTrashedFile: (String) -> Unit = {},
    onEmptyTrash: () -> Unit = {},
    onClearMessages: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (!uiState.isUnlocked) {
            if (uiState.isCalculatorDisguiseEnabled) {
                CalculatorLockScreen(
                    isVerifyingPin = uiState.isVerifyingPin,
                    onSubmitPinCandidate = onSubmitCalculatorPin
                )
            } else {
                LockedGateScreen(
                    uiState = uiState,
                    onUnlockClick = onUnlockClick,
                    onSetPinFromLockClick = onSetPinFromLockClick,
                    onTogglePinEntry = onTogglePinEntry,
                    onPinDigit = onPinDigit,
                    onPinBackspace = onPinBackspace,
                    onPinClear = onPinClear,
                    onPinSubmit = onPinSubmit
                )
            }
        } else {
            val viewerContent = uiState.activeViewerContent
            val loadingPreviewDoc = uiState.loadingPreviewDocument
            if (viewerContent != null || (uiState.isLoadingPreview && loadingPreviewDoc != null)) {
                InAppDocumentViewer(
                    content = viewerContent,
                    loadingDocument = loadingPreviewDoc,
                    isLoadingPreview = uiState.isLoadingPreview || viewerContent == null,
                    onClose = onCloseViewer,
                    onLockVault = onLockClick,
                    onOpenExternally = onOpenDocumentExternally,
                    onEditNote = {
                        viewerContent?.document?.id?.let(onEditNoteFromViewer)
                    }
                )
            } else {
                UnlockedVaultScreen(
                    uiState = uiState,
                    onLockClick = onLockClick,
                    onSearchQueryChange = onSearchQueryChange,
                    onSelectFolder = onSelectFolder,
                    onToggleViewMode = onToggleViewMode,
                    onRequestGridThumbnail = onRequestGridThumbnail,
                    onCreateFolder = onCreateFolder,
                    onRenameFolder = onRenameFolder,
                    onDeleteFolder = onDeleteFolder,
                    onUpdateItemFolder = onUpdateItemFolder,
                    onNewNoteClick = onNewNoteClick,
                    onPrivateCameraClick = onPrivateCameraClick,
                    onImportClick = onImportClick,
                    onOpenDocument = onOpenDocument,
                    onRestoreDocument = onRestoreDocument,
                    onDeleteDocument = onDeleteDocument,
                    onRestoreTrashedFile = onRestoreTrashedFile,
                    onPermanentlyDeleteTrashedFile = onPermanentlyDeleteTrashedFile,
                    onEmptyTrash = onEmptyTrash,
                    onSetVaultPin = onSetVaultPin,
                    onRemoveVaultPin = onRemoveVaultPin,
                    onSetDecoyPin = onSetDecoyPin,
                    onRemoveDecoyPin = onRemoveDecoyPin,
                    onSetPanicLockEnabled = onSetPanicLockEnabled,
                    onSetScreenProtectionEnabled = onSetScreenProtectionEnabled,
                    onSetCalculatorDisguiseEnabled = onSetCalculatorDisguiseEnabled,
                    onSetIntruderSnapEnabled = onSetIntruderSnapEnabled,
                    onViewBreakInSnap = onViewBreakInSnap,
                    onClearBreakInLogs = onClearBreakInLogs,
                    onConsumePinSettingsRequest = onConsumePinSettingsRequest,
                    onRequestBackupExport = onRequestBackupExport,
                    onRequestBackupImportPicker = onRequestBackupImportPicker,
                    onConfirmBackupImport = onConfirmBackupImport,
                    onCancelBackupImport = onCancelBackupImport,
                    onClearMessages = onClearMessages
                )
            }

            uiState.noteEditorState?.let { editorState ->
                NoteEditorDialog(
                    editorState = editorState,
                    availableFolders = uiState.availableFolders,
                    onDismiss = onDismissNoteEditor,
                    onSave = onSaveNote
                )
            }

            if (uiState.showPrivateCamera) {
                PrivateCameraDialog(
                    isScreenProtectionEnabled = uiState.isScreenProtectionEnabled,
                    isCapturing = uiState.isCapturingPrivatePhoto,
                    onDismiss = onDismissPrivateCamera,
                    onPhotoCaptured = onCapturePrivatePhoto,
                    onError = onPrivateCameraError
                )
            }
        }
    }
}

@Composable
private fun LockedGateScreen(
    uiState: VaultUiState,
    onUnlockClick: () -> Unit,
    onSetPinFromLockClick: () -> Unit,
    onTogglePinEntry: (Boolean) -> Unit,
    onPinDigit: (Char) -> Unit,
    onPinBackspace: () -> Unit,
    onPinClear: () -> Unit,
    onPinSubmit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GoponBoxEmblem(
            badgeSize = 92.dp,
            emblemSize = 60.dp,
            shape = CircleShape,
            contentDescription = "GoponBox Vault Shield"
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "গোপনবক্স",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Hardware-backed AES-256-GCM document vault.\nFiles stay isolated inside app-private storage.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = "Keystore TEE • AES-256-GCM • FLAG_SECURE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        val errorMessage = uiState.errorMessage
        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        if (uiState.isPinEntryMode && uiState.isPinConfigured) {
            VaultPinKeypadCard(
                enteredPinLength = uiState.enteredPin.length,
                cooldownSeconds = uiState.pinCooldownRemainingSeconds,
                isVerifying = uiState.isVerifyingPin,
                onDigit = onPinDigit,
                onBackspace = onPinBackspace,
                onClear = onPinClear,
                onSubmit = onPinSubmit,
                onSwitchToBiometrics = { onTogglePinEntry(false) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onUnlockClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Unlock with Biometrics Instead",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        } else {
            Button(
                onClick = onUnlockClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Emerald500,
                    contentColor = Emerald950
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Unlock with Biometrics",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (uiState.isPinConfigured) {
                OutlinedButton(
                    onClick = { onTogglePinEntry(true) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pin,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Use Vault PIN",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onSetPinFromLockClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Set Vault PIN",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultPinKeypadCard(
    enteredPinLength: Int,
    cooldownSeconds: Int,
    isVerifying: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
    onSwitchToBiometrics: () -> Unit
) {
    val keypadEnabled = cooldownSeconds <= 0 && !isVerifying

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Enter Vault PIN",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (cooldownSeconds > 0) {
                            "Cooldown active: ${cooldownSeconds}s"
                        } else {
                            "4–6 digit custom vault PIN"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (cooldownSeconds > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                TextButton(onClick = onSwitchToBiometrics) {
                    Text("Back")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(PinSecurityManager.MAX_PIN_LENGTH) { index ->
                    val filled = index < enteredPinLength
                    Box(
                        modifier = Modifier
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(
                                if (filled) MaterialTheme.colorScheme.primary
                                else Color.Transparent
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (filled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { digit ->
                            Surface(
                                onClick = { if (keypadEnabled) onDigit(digit[0]) },
                                enabled = keypadEnabled,
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = digit,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { if (keypadEnabled) onClear() },
                        enabled = keypadEnabled && enteredPinLength > 0,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        onClick = { if (keypadEnabled) onDigit('0') },
                        enabled = keypadEnabled,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "0",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Surface(
                        onClick = { if (keypadEnabled) onBackspace() },
                        enabled = keypadEnabled && enteredPinLength > 0,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace PIN digit",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onSubmit,
                enabled = keypadEnabled && enteredPinLength in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Emerald500,
                    contentColor = Emerald950
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Emerald950
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Verifying...", fontWeight = FontWeight.SemiBold)
                } else {
                    Text(
                        text = if (cooldownSeconds > 0) "Wait ${cooldownSeconds}s" else "Unlock with PIN",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockedVaultScreen(
    uiState: VaultUiState,
    onLockClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onToggleViewMode: () -> Unit,
    onRequestGridThumbnail: (VaultFileEntity) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onUpdateItemFolder: (String, String?) -> Unit,
    onNewNoteClick: () -> Unit,
    onPrivateCameraClick: () -> Unit,
    onImportClick: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onRestoreDocument: (String) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onRestoreTrashedFile: (String) -> Unit,
    onPermanentlyDeleteTrashedFile: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onSetVaultPin: (String, String) -> Unit,
    onRemoveVaultPin: () -> Unit,
    onSetDecoyPin: (String, String) -> Unit,
    onRemoveDecoyPin: () -> Unit,
    onSetPanicLockEnabled: (Boolean) -> Unit,
    onSetScreenProtectionEnabled: (Boolean) -> Unit,
    onSetCalculatorDisguiseEnabled: (Boolean) -> Unit,
    onSetIntruderSnapEnabled: (Boolean) -> Unit,
    onViewBreakInSnap: (String) -> Unit,
    onClearBreakInLogs: () -> Unit,
    onConsumePinSettingsRequest: () -> Unit,
    onRequestBackupExport: (String, String) -> Unit,
    onRequestBackupImportPicker: () -> Unit,
    onConfirmBackupImport: (String) -> Unit,
    onCancelBackupImport: () -> Unit,
    onClearMessages: () -> Unit
) {
    var pendingDeleteTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    var pendingRestoreTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    var pendingFolderTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    var pendingRenameFolder by remember { mutableStateOf<String?>(null) }
    var pendingDeleteFolder by remember { mutableStateOf<String?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showLocalUserProfileDialog by remember { mutableStateOf(false) }
    var showBackupRestoreDialog by remember { mutableStateOf(false) }
    val filteredFiles = uiState.filteredFiles
    val availableFolders = uiState.availableFolders
    val imagesCount = remember(uiState.files) { uiState.files.count(VaultUiState::matchesImagesFilter) }
    val videosCount = remember(uiState.files) { uiState.files.count(VaultUiState::matchesVideosFilter) }
    val audioCount = remember(uiState.files) { uiState.files.count(VaultUiState::matchesAudioFilter) }
    val documentsCount = remember(uiState.files) { uiState.files.count(VaultUiState::matchesDocumentsFilter) }
    val notesCount = remember(uiState.files) { uiState.files.count { it.isNote } }

    LaunchedEffect(uiState.openPinSettingsRequested) {
        if (uiState.openPinSettingsRequested) {
            showLocalUserProfileDialog = true
            onConsumePinSettingsRequest()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GoponBoxEmblem(
                            badgeSize = 36.dp,
                            emblemSize = 26.dp,
                            shape = RoundedCornerShape(10.dp),
                            contentDescription = "GoponBox Emblem"
                        )
                        Text(
                            text = "গোপনবক্স",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(onClick = onToggleViewMode) {
                            Icon(
                                imageVector = if (uiState.isGridView) {
                                    Icons.AutoMirrored.Rounded.ViewList
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = if (uiState.isGridView) {
                                    "Switch to List View"
                                } else {
                                    "Switch to Grid View"
                                },
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onLockClick) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Lock Vault",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { showLocalUserProfileDialog = true }) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = "Local User Profile",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            val actionsEnabled = !uiState.isImporting &&
                !uiState.isRestoring &&
                !uiState.isBackingUp &&
                !uiState.isRestoringBackup &&
                !uiState.isCapturingPrivatePhoto
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        if (actionsEnabled) {
                            onPrivateCameraClick()
                        }
                    },
                    shape = CircleShape,
                    containerColor = Slate800,
                    contentColor = Emerald400
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoCamera,
                        contentDescription = "Private Camera"
                    )
                }
                SmallFloatingActionButton(
                    onClick = {
                        if (actionsEnabled) {
                            onNewNoteClick()
                        }
                    },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "New Note"
                    )
                }
                FloatingActionButton(
                    onClick = {
                        if (actionsEnabled) {
                            onImportClick()
                        }
                    },
                    shape = CircleShape,
                    containerColor = Emerald500,
                    contentColor = Emerald950,
                    modifier = Modifier
                        .size(52.dp)
                        .semantics { contentDescription = "Import Document" }
                ) {
                    if (uiState.isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Emerald950
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Import Document"
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = { Text("Search documents, notes, or folders...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search"
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "filter_all") {
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == null,
                        onClick = { onSelectFolder(null) },
                        label = "All (${uiState.files.size})",
                        icon = null
                    )
                }

                item(key = "filter_images") {
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == VaultUiState.IMAGES_FILTER_TOKEN,
                        onClick = { onSelectFolder(VaultUiState.IMAGES_FILTER_TOKEN) },
                        label = "Images ($imagesCount)",
                        icon = Icons.Rounded.Image
                    )
                }

                item(key = "filter_videos") {
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == VaultUiState.VIDEOS_FILTER_TOKEN,
                        onClick = { onSelectFolder(VaultUiState.VIDEOS_FILTER_TOKEN) },
                        label = "Videos ($videosCount)",
                        icon = Icons.Rounded.Videocam
                    )
                }

                item(key = "filter_audio") {
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == VaultUiState.AUDIO_FILTER_TOKEN,
                        onClick = { onSelectFolder(VaultUiState.AUDIO_FILTER_TOKEN) },
                        label = "Audio ($audioCount)",
                        icon = Icons.Rounded.Audiotrack
                    )
                }

                item(key = "filter_documents") {
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == VaultUiState.DOCUMENTS_FILTER_TOKEN,
                        onClick = { onSelectFolder(VaultUiState.DOCUMENTS_FILTER_TOKEN) },
                        label = "Documents ($documentsCount)",
                        icon = Icons.Rounded.Description
                    )
                }

                item(key = "filter_notes") {
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == VaultUiState.NOTES_FILTER_TOKEN,
                        onClick = { onSelectFolder(VaultUiState.NOTES_FILTER_TOKEN) },
                        label = "Notes ($notesCount)",
                        icon = Icons.Rounded.EditNote
                    )
                }

                items(availableFolders, key = { "folder_$it" }) { folder ->
                    VaultHomeFilterChip(
                        selected = uiState.selectedFolder == folder,
                        onClick = { onSelectFolder(folder) },
                        label = folder,
                        icon = Icons.Rounded.Folder
                    )
                }

                item(key = "add_folder_chip") {
                    AssistChip(
                        onClick = { showCreateFolderDialog = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        label = { Text("+ Folder") }
                    )
                }
            }

            val feedbackText = uiState.errorMessage
                ?: uiState.statusMessage
                ?: if (uiState.isBackingUp) "Encrypting & writing .gbox backup..." else null
            val isErrorFeedback = uiState.errorMessage != null
            if (!feedbackText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isErrorFeedback) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = feedbackText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErrorFeedback) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onClearMessages,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss message",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (uiState.isShowingCategoryOverview) {
                val categoryOverviews = uiState.categoryOverviews
                val folderOverviews = uiState.folderOverviews
                if (uiState.isGridView) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 156.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(categoryOverviews, key = { "cat_grid_${it.token}" }) { category ->
                            VaultCategoryGridCard(
                                category = category,
                                onClick = { onSelectFolder(category.token) }
                            )
                        }
                        gridItems(folderOverviews, key = { "folder_grid_${it.name}" }) { folder ->
                            VaultGridFolderCard(
                                folderName = folder.name,
                                itemCount = folder.itemCount,
                                onClick = { onSelectFolder(folder.name) },
                                onRenameClick = { pendingRenameFolder = folder.name },
                                onDeleteClick = { pendingDeleteFolder = folder.name }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 156.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(categoryOverviews, key = { "cat_list_${it.token}" }) { category ->
                            VaultCategoryListCard(
                                category = category,
                                onClick = { onSelectFolder(category.token) }
                            )
                        }
                        items(folderOverviews, key = { "folder_list_${it.name}" }) { folder ->
                            VaultListFolderCard(
                                folderName = folder.name,
                                itemCount = folder.itemCount,
                                onClick = { onSelectFolder(folder.name) },
                                onRenameClick = { pendingRenameFolder = folder.name },
                                onDeleteClick = { pendingDeleteFolder = folder.name }
                            )
                        }
                    }
                }
            } else if (filteredFiles.isEmpty()) {
                val (emptyTitle, emptySubtitle) = when {
                    uiState.files.isEmpty() ->
                        "Your vault is empty" to "Tap \"+ New Note\" or \"Import Document\" to store encrypted items."
                    uiState.searchQuery.isNotBlank() ->
                        "No items match \"${uiState.searchQuery}\"" to "Try another keyword or clear active folder filter."
                    uiState.selectedFolder == VaultUiState.IMAGES_FILTER_TOKEN ->
                        "No encrypted images yet" to "Use Private Camera or import images to encrypt them here."
                    uiState.selectedFolder == VaultUiState.VIDEOS_FILTER_TOKEN ->
                        "No encrypted videos yet" to "Import video files to encrypt and play them securely."
                    uiState.selectedFolder == VaultUiState.AUDIO_FILTER_TOKEN ->
                        "No encrypted audio yet" to "Import audio files to play them privately inside the vault."
                    uiState.selectedFolder == VaultUiState.DOCUMENTS_FILTER_TOKEN ->
                        "No encrypted documents yet" to "Import PDFs, spreadsheets, or files to protect them here."
                    uiState.selectedFolder == VaultUiState.NOTES_FILTER_TOKEN ->
                        "No encrypted notes yet" to "Tap \"+ New Note\" to create an AES-256-GCM encrypted note."
                    uiState.selectedFolder != null ->
                        "No items in \"${uiState.selectedFolder}\"" to "Move an item here or create a new note in this folder."
                    else ->
                        "No matching items" to "Adjust your search or folder filter."
                }
                val emptyIcon = when (uiState.selectedFolder) {
                    VaultUiState.IMAGES_FILTER_TOKEN -> Icons.Rounded.Image
                    VaultUiState.VIDEOS_FILTER_TOKEN -> Icons.Rounded.Videocam
                    VaultUiState.AUDIO_FILTER_TOKEN -> Icons.Rounded.Audiotrack
                    VaultUiState.NOTES_FILTER_TOKEN -> Icons.Rounded.EditNote
                    else -> Icons.Rounded.Description
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = emptyIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = emptyTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = emptySubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else if (uiState.isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 156.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    gridItems(filteredFiles, key = { it.id }) { file ->
                        if (file.isNote) {
                            VaultGridNoteCard(
                                file = file,
                                previewText = uiState.gridNotePreviews[file.id],
                                isBusy = uiState.activeFileId == file.id,
                                onRequestPreview = { onRequestGridThumbnail(file) },
                                onOpenClick = { onOpenDocument(file.id) },
                                onFolderClick = { pendingFolderTarget = file },
                                onRestoreClick = { pendingRestoreTarget = file },
                                onDeleteClick = { pendingDeleteTarget = file }
                            )
                        } else {
                            VaultGridMediaDocumentCard(
                                file = file,
                                thumbnail = uiState.gridThumbnails[file.id],
                                isBusy = uiState.activeFileId == file.id,
                                onRequestThumbnail = { onRequestGridThumbnail(file) },
                                onOpenClick = { onOpenDocument(file.id) },
                                onFolderClick = { pendingFolderTarget = file },
                                onRestoreClick = { pendingRestoreTarget = file },
                                onDeleteClick = { pendingDeleteTarget = file }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 156.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredFiles, key = { it.id }) { file ->
                        VaultDocumentCard(
                            file = file,
                            isBusy = uiState.activeFileId == file.id,
                            onOpenClick = { onOpenDocument(file.id) },
                            onFolderClick = { pendingFolderTarget = file },
                            onRestoreClick = { pendingRestoreTarget = file },
                            onDeleteClick = { pendingDeleteTarget = file }
                        )
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onConfirmCreate = { folderName ->
                onCreateFolder(folderName)
                showCreateFolderDialog = false
            }
        )
    }

    pendingRenameFolder?.let { oldFolderName ->
        RenameFolderDialog(
            currentName = oldFolderName,
            onDismiss = { pendingRenameFolder = null },
            onConfirmRename = { newFolderName ->
                onRenameFolder(oldFolderName, newFolderName)
                pendingRenameFolder = null
            }
        )
    }

    pendingDeleteFolder?.let { folderToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteFolder = null },
            title = { Text("Delete Folder?") },
            text = {
                Text(
                    text = "Remove folder \"$folderToDelete\"? Any encrypted files and notes inside will remain safely stored in your vault."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteFolder(folderToDelete)
                        pendingDeleteFolder = null
                    }
                ) {
                    Text("Delete Folder", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteFolder = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingFolderTarget?.let { target ->
        MoveToFolderDialog(
            document = target,
            availableFolders = availableFolders,
            onDismiss = { pendingFolderTarget = null },
            onConfirmFolder = { newFolder ->
                onUpdateItemFolder(target.id, newFolder)
                pendingFolderTarget = null
            }
        )
    }

    pendingRestoreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRestoreTarget = null },
            title = { Text("Restore document to device?") },
            text = {
                Text(
                    "Restore '${target.originalName}' back to device storage and remove from vault?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRestoreDocument(target.id)
                        pendingRestoreTarget = null
                    }
                ) {
                    Text("Restore", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTarget = null },
            title = { Text("Move to Recycle Bin?") },
            text = {
                Text(
                    "\"${target.originalName}\" will be moved to the 30-day encrypted Recycle Bin and permanently deleted after 30 days."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDocument(target.id)
                        pendingDeleteTarget = null
                    }
                ) {
                    Text("Move to Bin", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showLocalUserProfileDialog) {
        LocalUserProfileDialog(
            isUnlocked = uiState.isUnlocked,
            isDecoySession = uiState.isDecoySession,
            isPinConfigured = uiState.isPinConfigured,
            isDecoyPinConfigured = uiState.isDecoyPinConfigured,
            isPanicLockEnabled = uiState.isPanicLockEnabled,
            isScreenProtectionEnabled = uiState.isScreenProtectionEnabled,
            isCalculatorDisguiseEnabled = uiState.isCalculatorDisguiseEnabled,
            isIntruderSnapEnabled = uiState.isIntruderSnapEnabled,
            breakInLogs = uiState.breakInLogs,
            trashedFiles = uiState.trashedFiles,
            onDismiss = { showLocalUserProfileDialog = false },
            onSavePin = { newPin, confirmPin ->
                onSetVaultPin(newPin, confirmPin)
            },
            onRemovePin = {
                onRemoveVaultPin()
            },
            onSaveDecoyPin = { decoyPin, confirmPin ->
                onSetDecoyPin(decoyPin, confirmPin)
            },
            onRemoveDecoyPin = {
                onRemoveDecoyPin()
            },
            onTogglePanicLock = onSetPanicLockEnabled,
            onToggleScreenProtection = onSetScreenProtectionEnabled,
            onToggleCalculatorDisguise = onSetCalculatorDisguiseEnabled,
            onToggleIntruderSnap = onSetIntruderSnapEnabled,
            onViewBreakInSnap = { fileId ->
                showLocalUserProfileDialog = false
                onViewBreakInSnap(fileId)
            },
            onClearBreakInLogs = onClearBreakInLogs,
            onRestoreTrashedFile = onRestoreTrashedFile,
            onPermanentlyDeleteTrashedFile = onPermanentlyDeleteTrashedFile,
            onEmptyTrash = onEmptyTrash,
            onOpenBackupDialog = {
                showLocalUserProfileDialog = false
                showBackupRestoreDialog = true
            },
            onSelectIntruderSnapsFolder = {
                showLocalUserProfileDialog = false
                onSelectFolder(VaultRepository.INTRUDER_SNAPS_FOLDER)
            }
        )
    }

    if (showBackupRestoreDialog) {
        BackupRestoreDialog(
            fileCount = uiState.files.size,
            onDismiss = { showBackupRestoreDialog = false },
            onExportClick = { passphrase, confirm ->
                showBackupRestoreDialog = false
                onRequestBackupExport(passphrase, confirm)
            },
            onImportClick = {
                showBackupRestoreDialog = false
                onRequestBackupImportPicker()
            }
        )
    }

    if (uiState.pendingBackupImportUri != null) {
        BackupPassphraseImportDialog(
            isRestoring = uiState.isRestoringBackup,
            errorMessage = uiState.errorMessage,
            onDismiss = onCancelBackupImport,
            onConfirm = onConfirmBackupImport
        )
    }
}

@Composable
private fun BackupRestoreDialog(
    fileCount: Int,
    onDismiss: () -> Unit,
    onExportClick: (String, String) -> Unit,
    onImportClick: () -> Unit
) {
    var isExportTab by remember { mutableStateOf(true) }
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val wipeAndDismiss = {
        passphrase = ""
        confirmPassphrase = ""
        localError = null
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = wipeAndDismiss,
        title = { Text("Encrypted Vault Backup (.gbox)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isExportTab) {
                        Button(
                            onClick = {
                                isExportTab = true
                                localError = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Export")
                        }
                        OutlinedButton(
                            onClick = {
                                isExportTab = false
                                passphrase = ""
                                confirmPassphrase = ""
                                localError = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Import")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                isExportTab = true
                                localError = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Export")
                        }
                        Button(
                            onClick = {
                                isExportTab = false
                                localError = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Import")
                        }
                    }
                }

                if (isExportTab) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "$fileCount file${if (fileCount == 1) "" else "s"} • PBKDF2 + AES-256-GCM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            localError = null
                        },
                        label = { Text("Backup passphrase (min 6 chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = confirmPassphrase,
                        onValueChange = {
                            confirmPassphrase = it
                            localError = null
                        },
                        label = { Text("Confirm passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )

                    localError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                } else {
                    Text(
                        text = "Select a .gbox encrypted backup file from device storage. You will enter its passphrase to decrypt and re-encrypt items under this device's Keystore key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            if (isExportTab) {
                TextButton(
                    onClick = {
                        when {
                            passphrase.length < VaultViewModel.MIN_BACKUP_PASSPHRASE_LENGTH ->
                                localError = "Passphrase must be at least ${VaultViewModel.MIN_BACKUP_PASSPHRASE_LENGTH} characters."
                            passphrase != confirmPassphrase ->
                                localError = "Passphrase confirmation does not match."
                            else -> {
                                val pass = passphrase
                                val confirm = confirmPassphrase
                                passphrase = ""
                                confirmPassphrase = ""
                                localError = null
                                onExportClick(pass, confirm)
                            }
                        }
                    }
                ) {
                    Text("Export .gbox", color = MaterialTheme.colorScheme.primary)
                }
            } else {
                TextButton(onClick = onImportClick) {
                    Text("Select .gbox File", color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = wipeAndDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun BackupPassphraseImportDialog(
    isRestoring: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {
            if (!isRestoring) {
                passphrase = ""
                onDismiss()
            }
        },
        title = { Text("Decrypt .gbox Backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Enter the passphrase that protects this .gbox backup archive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    enabled = !isRestoring,
                    label = { Text("Backup passphrase") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (isRestoring) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Decrypting and restoring files...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isRestoring && passphrase.isNotEmpty(),
                onClick = {
                    val pass = passphrase
                    passphrase = ""
                    onConfirm(pass)
                }
            ) {
                Text("Decrypt & Restore", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isRestoring,
                onClick = {
                    passphrase = ""
                    onDismiss()
                }
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun VaultHomeFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = icon?.let { vector ->
            {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

@Composable
private fun MirrorFlagSecureOnDialog(isScreenProtectionEnabled: Boolean) {
    val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
    LaunchedEffect(dialogWindow, isScreenProtectionEnabled) {
        if (dialogWindow != null) {
            if (isScreenProtectionEnabled) {
                dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                dialogWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

@Composable
private fun LocalUserProfileDialog(
    isUnlocked: Boolean,
    isDecoySession: Boolean,
    isPinConfigured: Boolean,
    isDecoyPinConfigured: Boolean,
    isPanicLockEnabled: Boolean,
    isScreenProtectionEnabled: Boolean,
    isCalculatorDisguiseEnabled: Boolean,
    isIntruderSnapEnabled: Boolean,
    breakInLogs: List<BreakInLogEntity>,
    trashedFiles: List<VaultFileEntity>,
    onDismiss: () -> Unit,
    onSavePin: (String, String) -> Unit,
    onRemovePin: () -> Unit,
    onSaveDecoyPin: (String, String) -> Unit,
    onRemoveDecoyPin: () -> Unit,
    onTogglePanicLock: (Boolean) -> Unit,
    onToggleScreenProtection: (Boolean) -> Unit,
    onToggleCalculatorDisguise: (Boolean) -> Unit,
    onToggleIntruderSnap: (Boolean) -> Unit,
    onViewBreakInSnap: (String) -> Unit,
    onClearBreakInLogs: () -> Unit,
    onRestoreTrashedFile: (String) -> Unit,
    onPermanentlyDeleteTrashedFile: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onOpenBackupDialog: () -> Unit,
    onSelectIntruderSnapsFolder: () -> Unit
) {
    var showPrimaryPinDialog by remember { mutableStateOf(false) }
    var showDecoyPinDialog by remember { mutableStateOf(false) }
    var showRecycleBinDialog by remember { mutableStateOf(false) }

    val primaryUnlocked = isUnlocked && !isDecoySession

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MirrorFlagSecureOnDialog(isScreenProtectionEnabled = isScreenProtectionEnabled)

        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Local User Profile",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Centered Profile Hero
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(92.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(CircleShape)
                                    .background(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                MaterialTheme.colorScheme.secondaryContainer
                                            )
                                        )
                                    )
                                    .border(
                                        width = 1.5.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Local User",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Hardware-Encrypted Vault Session",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "Device Keystore Active • Local Only",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Grouped Card 1 — SECURITY & VAULT PIN
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileSectionLabel(
                            title = "SECURITY & VAULT PIN",
                            icon = Icons.Rounded.VerifiedUser,
                            iconTint = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (primaryUnlocked) {
                                    ProfileActionRow(
                                        title = "Primary Vault PIN",
                                        subtitle = if (isPinConfigured) {
                                            "4 to 6 digit PBKDF2 authentication • Configured"
                                        } else {
                                            "4 to 6 digit PBKDF2 authentication • Not configured"
                                        },
                                        onClick = { showPrimaryPinDialog = true }
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )

                                    ProfileSwitchRow(
                                        title = "Decoy Vault PIN",
                                        subtitle = when {
                                            !isPinConfigured ->
                                                "Separate isolated decoy vault storage • Set Primary PIN first"
                                            isDecoyPinConfigured ->
                                                "Separate isolated decoy vault storage • Configured"
                                            else ->
                                                "Separate isolated decoy vault storage"
                                        },
                                        checked = isDecoyPinConfigured,
                                        enabled = isPinConfigured,
                                        onRowClick = if (isPinConfigured) {
                                            { showDecoyPinDialog = true }
                                        } else {
                                            null
                                        },
                                        onCheckedChange = { enabled ->
                                            if (enabled) {
                                                showDecoyPinDialog = true
                                            } else {
                                                onRemoveDecoyPin()
                                            }
                                        }
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )

                                    ProfileSwitchRow(
                                        title = "Calculator Disguise",
                                        subtitle = "Launcher camouflage & calculator lock screen",
                                        checked = isCalculatorDisguiseEnabled,
                                        enabled = isPinConfigured,
                                        onCheckedChange = onToggleCalculatorDisguise
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }

                                ProfileSwitchRow(
                                    title = "Face-Down Panic Lock",
                                    subtitle = "Lock vault instantly when phone is face down",
                                    checked = isPanicLockEnabled,
                                    onCheckedChange = onTogglePanicLock
                                )

                                if (primaryUnlocked) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                    ProfileSwitchRow(
                                        title = "Screen Protection (FLAG_SECURE)",
                                        subtitle = "Block screenshots, recordings & screen mirroring",
                                        checked = isScreenProtectionEnabled,
                                        onCheckedChange = onToggleScreenProtection
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                    ProfileSwitchRow(
                                        title = "Intruder Selfie (3 Failed PINs)",
                                        subtitle = "Capture front-camera snap on 3 wrong PINs",
                                        checked = isIntruderSnapEnabled,
                                        onCheckedChange = onToggleIntruderSnap
                                    )
                                } else {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                    Text(
                                        text = "Vault security settings remain locked in this session.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Grouped Card 2 — BREAK-IN AUDIT LOG (Primary Vault only)
                    if (primaryUnlocked) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ProfileSectionLabel(
                                title = "BREAK-IN AUDIT LOG",
                                icon = Icons.Rounded.Error,
                                iconTint = MaterialTheme.colorScheme.error
                            )
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Break-In Audit Log",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                        ) {
                                            Text(
                                                text = "${breakInLogs.size} attempts recorded",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    if (breakInLogs.isEmpty()) {
                                        Text(
                                            text = "No failed PIN attempts recorded.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        breakInLogs.take(15).forEachIndexed { index, entry ->
                                            if (index > 0) {
                                                HorizontalDivider(
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                            val stamp = remember(entry.timestamp) {
                                                SimpleDateFormat("MMM d, hh:mm a", Locale.getDefault())
                                                    .format(Date(entry.timestamp))
                                            }
                                            val summary = buildString {
                                                append(stamp)
                                                append(" • ")
                                                append(entry.consecutiveFailures)
                                                append(if (entry.consecutiveFailures == 1) " Failed PIN" else " Failed PINs")
                                                if (entry.triggeredLockout) {
                                                    append(" • Lockout Triggered")
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = summary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                entry.vaultFileId?.let { snapFileId ->
                                                    TextButton(
                                                        onClick = { onViewBreakInSnap(snapFileId) },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = "View Snap",
                                                            color = MaterialTheme.colorScheme.primary,
                                                            style = MaterialTheme.typography.labelMedium
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Icon(
                                                            imageVector = Icons.Rounded.PhotoCamera,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Text(
                                        text = "Intruder selfies are securely encrypted directly into the \"Intruder Snaps\" folder",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    if (breakInLogs.isNotEmpty()) {
                                        Box(modifier = Modifier.fillMaxWidth()) {
                                            OutlinedButton(
                                                onClick = onClearBreakInLogs,
                                                shape = RoundedCornerShape(10.dp),
                                                border = BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                                                ),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = "Clear Audit Logs",
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Grouped Card 3 — VAULT STORAGE & FOLDERS
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileSectionLabel(
                            title = "VAULT STORAGE & FOLDERS",
                            icon = null,
                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (primaryUnlocked) {
                                    ProfileActionRow(
                                        title = "Intruder Snaps Folder",
                                        subtitle = "View automated front-camera break-in captures",
                                        leadingIcon = Icons.Rounded.Folder,
                                        onClick = onSelectIntruderSnapsFolder
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }

                                ProfileActionRow(
                                    title = "Offline Backup (.gbox)",
                                    subtitle = "Password-encrypted backup & restore",
                                    leadingIcon = Icons.Rounded.Archive,
                                    onClick = onOpenBackupDialog
                                )

                                if (isUnlocked) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                    ProfileActionRow(
                                        title = "30-Day Recycle Bin",
                                        subtitle = "Soft-deleted items auto-purged after 30 days",
                                        leadingIcon = Icons.Rounded.DeleteOutline,
                                        badgeText = trashedFiles.size.takeIf { it > 0 }?.toString(),
                                        onClick = { showRecycleBinDialog = true }
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Local AES-256-GCM Encryption • Zero Cloud Sync",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showPrimaryPinDialog && primaryUnlocked) {
        PrimaryPinSetupDialog(
            isPinConfigured = isPinConfigured,
            isScreenProtectionEnabled = isScreenProtectionEnabled,
            onDismiss = { showPrimaryPinDialog = false },
            onSavePin = { pin, confirm ->
                onSavePin(pin, confirm)
                showPrimaryPinDialog = false
            },
            onRemovePin = {
                onRemovePin()
                showPrimaryPinDialog = false
            }
        )
    }

    if (showDecoyPinDialog && primaryUnlocked && isPinConfigured) {
        DecoyPinSetupDialog(
            isDecoyPinConfigured = isDecoyPinConfigured,
            isScreenProtectionEnabled = isScreenProtectionEnabled,
            onDismiss = { showDecoyPinDialog = false },
            onSaveDecoyPin = { pin, confirm ->
                onSaveDecoyPin(pin, confirm)
                showDecoyPinDialog = false
            },
            onRemoveDecoyPin = {
                onRemoveDecoyPin()
                showDecoyPinDialog = false
            }
        )
    }

    if (showRecycleBinDialog && isUnlocked) {
        RecycleBinDialog(
            trashedFiles = trashedFiles,
            isScreenProtectionEnabled = isScreenProtectionEnabled,
            onDismiss = { showRecycleBinDialog = false },
            onRestoreTrashedFile = onRestoreTrashedFile,
            onPermanentlyDeleteTrashedFile = onPermanentlyDeleteTrashedFile,
            onEmptyTrash = onEmptyTrash
        )
    }
}

@Composable
private fun ProfileSectionLabel(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    iconTint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileActionRow(
    title: String,
    subtitle: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (badgeText != null) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun ProfileSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onRowClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onRowClick != null) {
                    Modifier.clickable(enabled = enabled, onClick = onRowClick)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun PrimaryPinSetupDialog(
    isPinConfigured: Boolean,
    isScreenProtectionEnabled: Boolean,
    onDismiss: () -> Unit,
    onSavePin: (String, String) -> Unit,
    onRemovePin: () -> Unit
) {
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isPinConfigured) "Update Primary Vault PIN" else "Set Primary Vault PIN") },
        text = {
            MirrorFlagSecureOnDialog(isScreenProtectionEnabled = isScreenProtectionEnabled)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "4 to 6 digit numeric PIN derived via PBKDF2WithHmacSHA256 and sealed with Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { input ->
                        newPin = input.filter { it in '0'..'9' }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        localError = null
                    },
                    label = { Text("Primary PIN (4–6 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { input ->
                        confirmPin = input.filter { it in '0'..'9' }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        localError = null
                    },
                    label = { Text("Confirm Primary PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                localError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        newPin.length !in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH ->
                            localError = "PIN must be 4 to 6 digits."
                        newPin != confirmPin ->
                            localError = "PIN entries do not match."
                        else -> onSavePin(newPin, confirmPin)
                    }
                }
            ) {
                Text(if (isPinConfigured) "Update PIN" else "Save PIN", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isPinConfigured) {
                    TextButton(onClick = onRemovePin) {
                        Text("Remove PIN", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun DecoyPinSetupDialog(
    isDecoyPinConfigured: Boolean,
    isScreenProtectionEnabled: Boolean,
    onDismiss: () -> Unit,
    onSaveDecoyPin: (String, String) -> Unit,
    onRemoveDecoyPin: () -> Unit
) {
    var decoyPin by remember { mutableStateOf("") }
    var confirmDecoyPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isDecoyPinConfigured) "Update Decoy Vault PIN" else "Set Decoy Vault PIN") },
        text = {
            MirrorFlagSecureOnDialog(isScreenProtectionEnabled = isScreenProtectionEnabled)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Unlocking with this PIN opens a separate, isolated decoy vault.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = decoyPin,
                    onValueChange = { input ->
                        decoyPin = input.filter { it in '0'..'9' }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        localError = null
                    },
                    label = { Text("Decoy PIN (4–6 digits)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmDecoyPin,
                    onValueChange = { input ->
                        confirmDecoyPin = input.filter { it in '0'..'9' }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        localError = null
                    },
                    label = { Text("Confirm Decoy PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                localError?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        decoyPin.length !in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH ->
                            localError = "Decoy PIN must be 4 to 6 digits."
                        decoyPin != confirmDecoyPin ->
                            localError = "Decoy PIN entries do not match."
                        else -> onSaveDecoyPin(decoyPin, confirmDecoyPin)
                    }
                }
            ) {
                Text(if (isDecoyPinConfigured) "Update Decoy" else "Save Decoy PIN", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isDecoyPinConfigured) {
                    TextButton(onClick = onRemoveDecoyPin) {
                        Text("Remove Decoy", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun RecycleBinDialog(
    trashedFiles: List<VaultFileEntity>,
    isScreenProtectionEnabled: Boolean,
    onDismiss: () -> Unit,
    onRestoreTrashedFile: (String) -> Unit,
    onPermanentlyDeleteTrashedFile: (String) -> Unit,
    onEmptyTrash: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MirrorFlagSecureOnDialog(isScreenProtectionEnabled = isScreenProtectionEnabled)

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "30-Day Recycle Bin (${trashedFiles.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (trashedFiles.isNotEmpty()) {
                        TextButton(
                            onClick = onEmptyTrash,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("Empty Bin", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (trashedFiles.isEmpty()) {
                        Text(
                            text = "Recycle Bin is empty. Deleted items stay encrypted here for 30 days.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        trashedFiles.forEach { trashedItem ->
                            val daysLeft = VaultRepository.remainingTrashDays(
                                deletedAt = trashedItem.deletedAt ?: System.currentTimeMillis()
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = trashedItem.originalName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (daysLeft <= 0) {
                                                "Expires today • ${formatReadableSize(trashedItem.fileSizeBytes)}"
                                            } else {
                                                "$daysLeft day${if (daysLeft == 1) "" else "s"} left • ${formatReadableSize(trashedItem.fileSizeBytes)}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = { onRestoreTrashedFile(trashedItem.id) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.RestoreFromTrash,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Restore", color = MaterialTheme.colorScheme.primary)
                                        }
                                        TextButton(
                                            onClick = { onPermanentlyDeleteTrashedFile(trashedItem.id) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteForever,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Delete Forever", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(
    editorState: NoteEditorState,
    availableFolders: List<String>,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String, folderName: String?) -> Unit
) {
    var title by remember(editorState.documentId) { mutableStateOf(editorState.title) }
    var body by remember(editorState.documentId) { mutableStateOf(editorState.body) }
    var folderInput by remember(editorState.documentId) { mutableStateOf(editorState.folderName.orEmpty()) }
    var localError by remember(editorState.documentId) { mutableStateOf<String?>(null) }

    val wipeAndDismiss = {
        if (!editorState.isSaving) {
            title = ""
            body = ""
            folderInput = ""
            localError = null
            onDismiss()
        }
    }

    AlertDialog(
        onDismissRequest = wipeAndDismiss,
        title = {
            Text(
                if (editorState.documentId == null) {
                    "New Encrypted Note"
                } else {
                    "Edit Encrypted Note"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        localError = null
                    },
                    enabled = !editorState.isSaving,
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { folderInput = it },
                    enabled = !editorState.isSaving,
                    label = { Text("Folder (optional)") },
                    placeholder = { Text("e.g., Finance, Identity, Recovery") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (folderInput.isNotEmpty() && !editorState.isSaving) {
                            IconButton(onClick = { folderInput = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear folder",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (availableFolders.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableFolders, key = { "note_folder_$it" }) { existingFolder ->
                            FilterChip(
                                selected = folderInput.trim() == existingFolder,
                                onClick = {
                                    folderInput = if (folderInput.trim() == existingFolder) {
                                        ""
                                    } else {
                                        existingFolder
                                    }
                                },
                                label = { Text(existingFolder) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    enabled = !editorState.isSaving,
                    label = { Text("Encrypted Body") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )

                localError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !editorState.isSaving,
                onClick = {
                    val trimmedTitle = title.trim()
                    if (trimmedTitle.isEmpty()) {
                        localError = "Note title must not be empty."
                    } else {
                        val savedBody = body
                        val savedFolder = folderInput.trim().takeIf { it.isNotEmpty() }
                        title = ""
                        body = ""
                        folderInput = ""
                        localError = null
                        onSave(trimmedTitle, savedBody, savedFolder)
                    }
                }
            ) {
                Text(
                    text = if (editorState.isSaving) "Encrypting..." else "Save Note",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !editorState.isSaving,
                onClick = wipeAndDismiss
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun CreateFolderDialog(
    onDismiss: () -> Unit,
    onConfirmCreate: (String) -> Unit
) {
    var folderNameInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Create an empty folder to organize encrypted documents and notes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = folderNameInput,
                    onValueChange = {
                        folderNameInput = it
                        localError = null
                    },
                    label = { Text("Folder name") },
                    placeholder = { Text("e.g., Finance, Identity, Legal") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                localError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = folderNameInput.trim()
                    when {
                        trimmed.isEmpty() ->
                            localError = "Folder name must not be empty."
                        VaultUiState.isVirtualFilterToken(trimmed) ->
                            localError = "That folder name is reserved."
                        else ->
                            onConfirmCreate(trimmed)
                    }
                }
            ) {
                Text("Create", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RenameFolderDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirmRename: (String) -> Unit
) {
    var folderNameInput by remember(currentName) { mutableStateOf(currentName) }
    var localError by remember(currentName) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = folderNameInput,
                    onValueChange = {
                        folderNameInput = it
                        localError = null
                    },
                    label = { Text("Folder name") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                localError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = folderNameInput.trim()
                    when {
                        trimmed.isEmpty() ->
                            localError = "Folder name must not be empty."
                        VaultUiState.isVirtualFilterToken(trimmed) ->
                            localError = "That folder name is reserved."
                        trimmed == currentName ->
                            localError = "Enter a different folder name."
                        else ->
                            onConfirmRename(trimmed)
                    }
                }
            ) {
                Text("Rename", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun MoveToFolderDialog(
    document: VaultFileEntity,
    availableFolders: List<String>,
    onDismiss: () -> Unit,
    onConfirmFolder: (String?) -> Unit
) {
    var folderNameInput by remember(document.id) { mutableStateOf(document.folderName.orEmpty()) }
    var localError by remember(document.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Assign a folder for \"${document.originalName}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = folderNameInput,
                    onValueChange = {
                        folderNameInput = it
                        localError = null
                    },
                    label = { Text("Folder name") },
                    placeholder = { Text("Leave blank to remove from folder") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (folderNameInput.isNotEmpty()) {
                            IconButton(onClick = { folderNameInput = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear folder name",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (availableFolders.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableFolders, key = { "move_folder_$it" }) { existingFolder ->
                            FilterChip(
                                selected = folderNameInput.trim() == existingFolder,
                                onClick = {
                                    folderNameInput = existingFolder
                                    localError = null
                                },
                                label = { Text(existingFolder) }
                            )
                        }
                    }
                }

                localError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = folderNameInput.trim()
                    if (VaultUiState.isVirtualFilterToken(trimmed)) {
                        localError = "That folder name is reserved."
                    } else {
                        onConfirmFolder(trimmed.takeIf { it.isNotEmpty() })
                    }
                }
            ) {
                Text("Apply", color = MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!document.folderName.isNullOrBlank()) {
                    TextButton(onClick = { onConfirmFolder(null) }) {
                        Text("Unfile", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun VaultDocumentCard(
    file: VaultFileEntity,
    isBusy: Boolean,
    onOpenClick: () -> Unit,
    onFolderClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        onClick = onOpenClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (file.isNote) Icons.Rounded.EditNote else Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.originalName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = if (file.isNote) "NOTE" else shortMimeLabel(file.mimeType),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        if (!file.folderName.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = file.folderName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Text(
                            text = formatReadableSize(file.fileSizeBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onFolderClick,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileMove,
                        contentDescription = "Move ${file.originalName} to folder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }

                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 10.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    IconButton(
                        onClick = onOpenClick,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "View ${file.originalName} in-app",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onRestoreClick,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Restore ${file.originalName} to device",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete ${file.originalName}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

private fun overviewCategoryIcon(token: String): androidx.compose.ui.graphics.vector.ImageVector {
    return when (token) {
        VaultUiState.IMAGES_FILTER_TOKEN -> Icons.Rounded.Image
        VaultUiState.VIDEOS_FILTER_TOKEN -> Icons.Rounded.VideoLibrary
        VaultUiState.AUDIO_FILTER_TOKEN -> Icons.Rounded.AudioFile
        VaultUiState.NOTES_FILTER_TOKEN -> Icons.Rounded.StickyNote2
        else -> Icons.Rounded.Description
    }
}

@Composable
private fun VaultCategoryGridCard(
    category: VaultCategoryOverview,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = overviewCategoryIcon(category.token),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column {
                Text(
                    text = category.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${category.itemCount} item${if (category.itemCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VaultCategoryListCard(
    category: VaultCategoryOverview,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = overviewCategoryIcon(category.token),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${category.itemCount} item${if (category.itemCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VaultGridFolderCard(
    folderName: String,
    itemCount: Int,
    onClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                VaultFolderOverflowMenu(
                    folderName = folderName,
                    onRenameClick = onRenameClick,
                    onDeleteClick = onDeleteClick
                )
            }
            Column(modifier = Modifier.padding(end = 8.dp)) {
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$itemCount item${if (itemCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VaultListFolderCard(
    folderName: String,
    itemCount: Int,
    onClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$itemCount item${if (itemCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            VaultFolderOverflowMenu(
                folderName = folderName,
                onRenameClick = onRenameClick,
                onDeleteClick = onDeleteClick
            )
        }
    }
}

@Composable
private fun VaultFolderOverflowMenu(
    folderName: String,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "Folder options for $folderName",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("Rename Folder") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onRenameClick()
                }
            )
            DropdownMenuItem(
                text = { Text("Delete Folder", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onDeleteClick()
                }
            )
        }
    }
}

@Composable
private fun VaultGridMediaDocumentCard(
    file: VaultFileEntity,
    thumbnail: android.graphics.Bitmap?,
    isBusy: Boolean,
    onRequestThumbnail: () -> Unit,
    onOpenClick: () -> Unit,
    onFolderClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val isImage = file.mimeType.startsWith("image/", ignoreCase = true)
    val isPdf = file.mimeType.equals("application/pdf", ignoreCase = true)
    LaunchedEffect(file.id) {
        if (isImage || isPdf) {
            onRequestThumbnail()
        }
    }

    val typeIcon = when {
        isImage -> Icons.Rounded.Image
        isPdf -> Icons.Rounded.PictureAsPdf
        file.mimeType.startsWith("video/", ignoreCase = true) -> Icons.Rounded.VideoFile
        file.mimeType.startsWith("audio/", ignoreCase = true) -> Icons.Rounded.AudioFile
        else -> Icons.Rounded.Description
    }

    Surface(
        onClick = onOpenClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(196.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = file.originalName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = typeIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                }

                if (isBusy) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.originalName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatReadableSize(file.fileSizeBytes)} • ${formatShortDate(file.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VaultCardOverflowMenu(
                    fileName = file.originalName,
                    onFolderClick = onFolderClick,
                    onRestoreClick = onRestoreClick,
                    onDeleteClick = onDeleteClick
                )
            }
        }
    }
}

@Composable
private fun VaultGridNoteCard(
    file: VaultFileEntity,
    previewText: String?,
    isBusy: Boolean,
    onRequestPreview: () -> Unit,
    onOpenClick: () -> Unit,
    onFolderClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    LaunchedEffect(file.id) {
        onRequestPreview()
    }

    Surface(
        onClick = onOpenClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .height(196.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "NOTE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    VaultCardOverflowMenu(
                        fileName = file.originalName,
                        onFolderClick = onFolderClick,
                        onRestoreClick = onRestoreClick,
                        onDeleteClick = onDeleteClick
                    )
                }
            }

            Text(
                text = file.originalName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp)
            )

            Text(
                text = formatShortDate(file.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier.padding(end = 8.dp)
            )

            Text(
                text = previewText?.takeIf { it.isNotBlank() } ?: "Encrypted note content",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
    }
}

@Composable
private fun VaultCardOverflowMenu(
    fileName: String,
    onFolderClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More actions for $fileName",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("Restore to Device") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onRestoreClick()
                }
            )
            DropdownMenuItem(
                text = { Text("Move to Folder") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DriveFileMove,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onFolderClick()
                }
            )
            DropdownMenuItem(
                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    expanded = false
                    onDeleteClick()
                }
            )
        }
    }
}

private fun formatShortDate(timestampMs: Long): String {
    return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestampMs))
}

private fun shortMimeLabel(mimeType: String): String {
    val subtype = mimeType.substringAfter('/', mimeType).uppercase(Locale.US)
    return if (subtype.length > 10) subtype.take(10) else subtype
}

internal fun formatReadableSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

@Composable
internal fun CalculatorLockScreen(
    isVerifyingPin: Boolean,
    onSubmitPinCandidate: (String, (Boolean) -> Unit) -> Unit
) {
    val engine = remember { CalculatorEngine() }
    var calcState by remember { mutableStateOf(engine.state) }

    val handleDigit: (Char) -> Unit = { digit ->
        if (!isVerifyingPin) {
            engine.pressDigit(digit)
            calcState = engine.state
        }
    }
    val handleOperator: (Char) -> Unit = { op ->
        if (!isVerifyingPin) {
            engine.pressOperator(op)
            calcState = engine.state
        }
    }
    val handleDecimal: () -> Unit = {
        if (!isVerifyingPin) {
            engine.pressDecimal()
            calcState = engine.state
        }
    }
    val handleBackspace: () -> Unit = {
        if (!isVerifyingPin) {
            engine.pressBackspace()
            calcState = engine.state
        }
    }
    val handleClear: () -> Unit = {
        if (!isVerifyingPin) {
            engine.clear()
            calcState = engine.state
        }
    }
    val handleEquals: () -> Unit = {
        if (!isVerifyingPin) {
            val pinCandidate = engine.currentPinCandidate()
            if (pinCandidate != null &&
                pinCandidate.length in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH
            ) {
                onSubmitPinCandidate(pinCandidate) { unlocked ->
                    if (unlocked) {
                        engine.clear()
                    } else {
                        engine.evaluate()
                    }
                    calcState = engine.state
                }
            } else {
                engine.evaluate()
                calcState = engine.state
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Calculator",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = Slate400
            )
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Slate900,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = calcState.display,
                        fontSize = if (calcState.display.length > 12) 32.sp else 44.sp,
                        fontWeight = FontWeight.Light,
                        color = Slate100,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CalculatorKeyButton(
                    label = "C",
                    containerColor = Slate700,
                    contentColor = Amber400,
                    modifier = Modifier.weight(2f),
                    onClick = handleClear
                )
                CalculatorKeyButton(
                    label = "⌫",
                    containerColor = Slate700,
                    contentColor = Slate100,
                    modifier = Modifier.weight(1f),
                    onClick = handleBackspace
                )
                CalculatorKeyButton(
                    label = "÷",
                    containerColor = Color(0xFF1E3A5F),
                    contentColor = Color(0xFF93C5FD),
                    modifier = Modifier.weight(1f),
                    onClick = { handleOperator('÷') }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CalculatorKeyButton("7", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('7') }
                CalculatorKeyButton("8", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('8') }
                CalculatorKeyButton("9", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('9') }
                CalculatorKeyButton(
                    label = "×",
                    containerColor = Color(0xFF1E3A5F),
                    contentColor = Color(0xFF93C5FD),
                    modifier = Modifier.weight(1f),
                    onClick = { handleOperator('×') }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CalculatorKeyButton("4", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('4') }
                CalculatorKeyButton("5", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('5') }
                CalculatorKeyButton("6", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('6') }
                CalculatorKeyButton(
                    label = "-",
                    containerColor = Color(0xFF1E3A5F),
                    contentColor = Color(0xFF93C5FD),
                    modifier = Modifier.weight(1f),
                    onClick = { handleOperator('-') }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CalculatorKeyButton("1", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('1') }
                CalculatorKeyButton("2", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('2') }
                CalculatorKeyButton("3", Slate800, Slate100, Modifier.weight(1f)) { handleDigit('3') }
                CalculatorKeyButton(
                    label = "+",
                    containerColor = Color(0xFF1E3A5F),
                    contentColor = Color(0xFF93C5FD),
                    modifier = Modifier.weight(1f),
                    onClick = { handleOperator('+') }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CalculatorKeyButton("0", Slate800, Slate100, Modifier.weight(2f)) { handleDigit('0') }
                CalculatorKeyButton(".", Slate800, Slate100, Modifier.weight(1f), onClick = handleDecimal)
                CalculatorKeyButton(
                    label = "=",
                    containerColor = Amber400,
                    contentColor = Color(0xFF0F172A),
                    modifier = Modifier.weight(1f),
                    onClick = handleEquals
                )
            }
        }
    }
}

@Composable
private fun CalculatorKeyButton(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.height(64.dp)
    ) {
        Text(
            text = label,
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun PrivateCameraDialog(
    isScreenProtectionEnabled: Boolean,
    isCapturing: Boolean,
    onDismiss: () -> Unit,
    onPhotoCaptured: (ByteArray) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val previewView = remember(context) { PreviewView(context) }

    var lensFacing by remember { mutableStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isLocalCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var cameraHint by remember { mutableStateOf<String?>(null) }
    var activeImageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val hasCameraPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    Dialog(
        onDismissRequest = {
            if (!isCapturing && !isLocalCapturing) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(dialogWindow, isScreenProtectionEnabled) {
            if (dialogWindow != null) {
                if (isScreenProtectionEnabled) {
                    dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    dialogWindow.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }

        DisposableEffect(lifecycleOwner, hasCameraPermission, lensFacing) {
            var disposed = false
            activeImageCapture = null
            if (!hasCameraPermission) {
                cameraError = "Camera permission is required to capture zero-gallery photos."
                return@DisposableEffect onDispose {}
            }

            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener(
                {
                    if (disposed) return@addListener
                    try {
                        val provider = cameraProviderFuture.get()
                        boundProvider = provider

                        val requestedSelector = CameraSelector.Builder()
                            .requireLensFacing(lensFacing)
                            .build()
                        val resolvedSelector = when {
                            provider.hasCamera(requestedSelector) -> requestedSelector
                            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> {
                                lensFacing = CameraSelector.LENS_FACING_BACK
                                CameraSelector.DEFAULT_BACK_CAMERA
                            }
                            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> {
                                lensFacing = CameraSelector.LENS_FACING_FRONT
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            }
                            else -> null
                        }

                        if (resolvedSelector == null) {
                            cameraError = "No hardware camera is available on this device."
                            return@addListener
                        }

                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val imageCapture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .build()

                        provider.unbindAll()
                        val camera = provider.bindToLifecycle(
                            lifecycleOwner,
                            resolvedSelector,
                            preview,
                            imageCapture
                        )
                        val flashAvailable = camera.cameraInfo.hasFlashUnit()
                        hasFlashUnit = flashAvailable
                        imageCapture.flashMode = if (flashEnabled && flashAvailable) {
                            ImageCapture.FLASH_MODE_ON
                        } else {
                            ImageCapture.FLASH_MODE_OFF
                        }
                        activeImageCapture = imageCapture
                        cameraError = null
                    } catch (t: Throwable) {
                        activeImageCapture = null
                        cameraError = t.message ?: "Unable to initialize device camera."
                    }
                },
                mainExecutor
            )

            onDispose {
                disposed = true
                activeImageCapture = null
                runCatching { boundProvider?.unbindAll() }
            }
        }

        LaunchedEffect(flashEnabled, hasFlashUnit, activeImageCapture) {
            activeImageCapture?.flashMode = if (flashEnabled && hasFlashUnit) {
                ImageCapture.FLASH_MODE_ON
            } else {
                ImageCapture.FLASH_MODE_OFF
            }
        }

        val captureBusy = isCapturing || isLocalCapturing

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            if (hasCameraPermission && cameraError == null) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        if (!captureBusy) {
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Slate900.copy(alpha = 0.78f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Private Camera",
                        tint = Slate100
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Slate900.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, Emerald400.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Zero-Gallery Capture",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Emerald400,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = {
                            if (hasFlashUnit) {
                                flashEnabled = !flashEnabled
                                cameraHint = null
                            } else {
                                cameraHint = "Flash unavailable on active lens."
                            }
                        },
                        enabled = !captureBusy && activeImageCapture != null,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Slate900.copy(alpha = 0.78f))
                    ) {
                        Icon(
                            imageVector = if (flashEnabled && hasFlashUnit) {
                                Icons.Rounded.FlashOn
                            } else {
                                Icons.Rounded.FlashOff
                            },
                            contentDescription = if (flashEnabled) "Disable Flash" else "Enable Flash",
                            tint = if (flashEnabled && hasFlashUnit) Amber400 else Slate100
                        )
                    }

                    IconButton(
                        onClick = {
                            val nextFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                CameraSelector.LENS_FACING_FRONT
                            } else {
                                CameraSelector.LENS_FACING_BACK
                            }
                            val nextSelector = CameraSelector.Builder()
                                .requireLensFacing(nextFacing)
                                .build()
                            val provider = boundProvider
                            if (provider != null && !runCatching { provider.hasCamera(nextSelector) }.getOrDefault(false)) {
                                cameraHint = "Alternate lens unavailable on this device."
                            } else {
                                cameraHint = null
                                flashEnabled = false
                                lensFacing = nextFacing
                            }
                        },
                        enabled = !captureBusy && hasCameraPermission,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Slate900.copy(alpha = 0.78f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = "Switch Camera Lens",
                            tint = Slate100
                        )
                    }
                }
            }

            if (cameraError != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Slate900),
                    border = BorderStroke(1.dp, Rose400.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = Rose400,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "Camera Unavailable",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Slate100
                        )
                        Text(
                            text = cameraError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Slate400,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Emerald500,
                                contentColor = Emerald950
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Close", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp, start = 20.dp, end = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                cameraHint?.let { hintText ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Slate900.copy(alpha = 0.86f)
                    ) {
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.labelMedium,
                            color = Slate100,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(3.dp, Color.White, CircleShape)
                        .padding(6.dp)
                ) {
                    Button(
                        onClick = {
                            val capture = activeImageCapture ?: return@Button
                            if (captureBusy) return@Button
                            isLocalCapturing = true
                            cameraHint = null
                            PrivateCameraCapture.captureInMemory(
                                imageCapture = capture,
                                executor = mainExecutor,
                                onImageCaptured = { bytes ->
                                    isLocalCapturing = false
                                    onPhotoCaptured(bytes)
                                },
                                onError = { err ->
                                    isLocalCapturing = false
                                    val msg = err.message ?: "Failed to capture image."
                                    cameraError = msg
                                    onError(msg)
                                }
                            )
                        },
                        enabled = !captureBusy && activeImageCapture != null && cameraError == null,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Emerald500,
                            disabledContainerColor = Slate700
                        ),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (captureBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.5.dp,
                                color = Emerald950
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = "Capture Encrypted Photo",
                                tint = Emerald950,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
