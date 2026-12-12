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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
    onCreateFolder: (String) -> Unit = {},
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
                    onCreateFolder = onCreateFolder,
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
    onCreateFolder: (String) -> Unit,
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
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showLocalUserProfileDialog by remember { mutableStateOf(false) }
    var showBackupRestoreDialog by remember { mutableStateOf(false) }
    val filteredFiles = uiState.filteredFiles
    val availableFolders = uiState.availableFolders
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
            TopAppBar(
                title = {
                    Row(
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
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showBackupRestoreDialog = true },
                        enabled = !uiState.isBackingUp && !uiState.isRestoringBackup
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Archive,
                            contentDescription = "Backup & Restore (.gbox)",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showLocalUserProfileDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = "Local User Profile",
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
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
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
                    FilterChip(
                        selected = uiState.selectedFolder == null,
                        onClick = { onSelectFolder(null) },
                        label = { Text("All (${uiState.files.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }

                item(key = "filter_notes") {
                    FilterChip(
                        selected = uiState.selectedFolder == VaultUiState.NOTES_FILTER_TOKEN,
                        onClick = { onSelectFolder(VaultUiState.NOTES_FILTER_TOKEN) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Notes ($notesCount)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }

                items(availableFolders, key = { "folder_$it" }) { folder ->
                    FilterChip(
                        selected = uiState.selectedFolder == folder,
                        onClick = { onSelectFolder(folder) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(folder) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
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

            if (filteredFiles.isEmpty()) {
                val (emptyTitle, emptySubtitle) = when {
                    uiState.files.isEmpty() ->
                        "Your vault is empty" to "Tap \"+ New Note\" or \"Import Document\" to store encrypted items."
                    uiState.searchQuery.isNotBlank() ->
                        "No items match \"${uiState.searchQuery}\"" to "Try another keyword or clear active folder filter."
                    uiState.selectedFolder == VaultUiState.NOTES_FILTER_TOKEN ->
                        "No encrypted notes yet" to "Tap \"+ New Note\" to create an AES-256-GCM encrypted note."
                    uiState.selectedFolder != null ->
                        "No items in \"${uiState.selectedFolder}\"" to "Move an item here or create a new note in this folder."
                    else ->
                        "No matching items" to "Adjust your search or folder filter."
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (uiState.selectedFolder == VaultUiState.NOTES_FILTER_TOKEN) {
                                Icons.Rounded.EditNote
                            } else {
                                Icons.Rounded.Description
                            },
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
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var decoyPin by remember { mutableStateOf("") }
    var confirmDecoyPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val clearAndDismiss = {
        newPin = ""
        confirmPin = ""
        decoyPin = ""
        confirmDecoyPin = ""
        localError = null
        onDismiss()
    }

    Dialog(
        onDismissRequest = clearAndDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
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

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Local User",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Hardware-Encrypted Local Vault",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = clearAndDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Local User Profile"
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Section 1 — Security & Vault PIN
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate950),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Security & Vault PIN",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            ProfileToggleRow(
                                title = "Face-Down Panic Lock",
                                subtitle = "Immediately lock vault when device is placed face-down",
                                checked = isPanicLockEnabled,
                                onCheckedChange = onTogglePanicLock
                            )

                            if (isUnlocked && !isDecoySession) {
                                ProfileToggleRow(
                                    title = "Screen Protection (FLAG_SECURE)",
                                    subtitle = "Block screenshots & recents previews unless presenting",
                                    checked = isScreenProtectionEnabled,
                                    onCheckedChange = onToggleScreenProtection
                                )

                                ProfileToggleRow(
                                    title = "Calculator Disguise",
                                    subtitle = if (isPinConfigured) {
                                        "Camouflage launcher icon & lock screen as a working Calculator"
                                    } else {
                                        "Configure a Primary PIN below to enable Calculator Disguise"
                                    },
                                    checked = isCalculatorDisguiseEnabled,
                                    enabled = isPinConfigured,
                                    onCheckedChange = onToggleCalculatorDisguise
                                )

                                ProfileToggleRow(
                                    title = "Intruder Selfie (3 Failed PINs)",
                                    subtitle = "Silently encrypt front-camera photo after 3 wrong PINs",
                                    checked = isIntruderSnapEnabled,
                                    onCheckedChange = onToggleIntruderSnap
                                )

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = if (isPinConfigured) {
                                            "Primary PIN Active • PBKDF2 + Keystore AES-256-GCM"
                                        } else {
                                            "Optional 4–6 Digit Primary Vault PIN"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isPinConfigured) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }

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

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            when {
                                                newPin.length !in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH ->
                                                    localError = "PIN must be 4 to 6 digits."
                                                newPin != confirmPin ->
                                                    localError = "PIN entries do not match."
                                                else -> {
                                                    val pin = newPin
                                                    val confirm = confirmPin
                                                    newPin = ""
                                                    confirmPin = ""
                                                    localError = null
                                                    onSavePin(pin, confirm)
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(if (isPinConfigured) "Update PIN" else "Save PIN")
                                    }
                                    if (isPinConfigured) {
                                        TextButton(
                                            onClick = {
                                                newPin = ""
                                                confirmPin = ""
                                                decoyPin = ""
                                                confirmDecoyPin = ""
                                                localError = null
                                                onRemovePin()
                                            }
                                        ) {
                                            Text("Remove PIN", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = if (isDecoyPinConfigured) {
                                            "Decoy Vault PIN Active • Opens Isolated Decoy Space"
                                        } else {
                                            "Optional 4–6 Digit Decoy Vault PIN"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isDecoyPinConfigured) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }

                                if (!isPinConfigured) {
                                    Text(
                                        text = "Set a primary Vault PIN above before enabling a Decoy PIN.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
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

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                when {
                                                    decoyPin.length !in PinSecurityManager.MIN_PIN_LENGTH..PinSecurityManager.MAX_PIN_LENGTH ->
                                                        localError = "Decoy PIN must be 4 to 6 digits."
                                                    decoyPin != confirmDecoyPin ->
                                                        localError = "Decoy PIN entries do not match."
                                                    else -> {
                                                        val pin = decoyPin
                                                        val confirm = confirmDecoyPin
                                                        decoyPin = ""
                                                        confirmDecoyPin = ""
                                                        localError = null
                                                        onSaveDecoyPin(pin, confirm)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(if (isDecoyPinConfigured) "Update Decoy" else "Save Decoy PIN")
                                        }
                                        if (isDecoyPinConfigured) {
                                            TextButton(
                                                onClick = {
                                                    decoyPin = ""
                                                    confirmDecoyPin = ""
                                                    localError = null
                                                    onRemoveDecoyPin()
                                                }
                                            ) {
                                                Text("Remove Decoy", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "Vault security settings remain locked in this session.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            localError?.let { message ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    // Section 2 — Break-In Audit Log (Primary Vault only)
                    if (isUnlocked && !isDecoySession) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Slate950),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Break-In Audit Log (${breakInLogs.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (breakInLogs.isNotEmpty()) {
                                        TextButton(
                                            onClick = onClearBreakInLogs,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("Clear Log", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }

                                if (breakInLogs.isEmpty()) {
                                    Text(
                                        text = "No failed PIN attempts recorded.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    breakInLogs.take(15).forEach { entry ->
                                        val stamp = remember(entry.timestamp) {
                                            SimpleDateFormat("MMM d, yyyy • HH:mm:ss", Locale.getDefault())
                                                .format(Date(entry.timestamp))
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = stamp,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "${entry.consecutiveFailures} failure${if (entry.consecutiveFailures == 1) "" else "s"}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        if (entry.triggeredLockout) {
                                                            Surface(
                                                                shape = RoundedCornerShape(999.dp),
                                                                color = Rose950
                                                            ) {
                                                                Text(
                                                                    text = "LOCKOUT",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Rose400,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                entry.vaultFileId?.let { snapFileId ->
                                                    TextButton(
                                                        onClick = { onViewBreakInSnap(snapFileId) },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                                    ) {
                                                        Text("View Snap", color = MaterialTheme.colorScheme.primary)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Section 3 — 30-Day Recycle Bin
                    if (isUnlocked) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Slate950),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "30-Day Recycle Bin (${trashedFiles.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (trashedFiles.isNotEmpty()) {
                                        TextButton(
                                            onClick = onEmptyTrash,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text("Empty Bin", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }

                                if (trashedFiles.isEmpty()) {
                                    Text(
                                        text = "Recycle Bin is empty. Deleted items stay encrypted here for 30 days.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    trashedFiles.take(15).forEach { trashedItem ->
                                        val daysLeft = VaultRepository.remainingTrashDays(
                                            deletedAt = trashedItem.deletedAt ?: System.currentTimeMillis()
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = trashedItem.originalName,
                                                        style = MaterialTheme.typography.labelMedium,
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
                                                    IconButton(
                                                        onClick = { onRestoreTrashedFile(trashedItem.id) },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.RestoreFromTrash,
                                                            contentDescription = "Restore ${trashedItem.originalName}",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { onPermanentlyDeleteTrashedFile(trashedItem.id) },
                                                        modifier = Modifier.size(36.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteForever,
                                                            contentDescription = "Delete Forever ${trashedItem.originalName}",
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Section 4 — Vault Storage & Backup
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Slate950),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Vault Storage & Backup",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOpenBackupDialog,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Archive,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Backup / Restore (.gbox)")
                                }
                            }
                            if (isUnlocked && !isDecoySession) {
                                OutlinedButton(
                                    onClick = onSelectIntruderSnapsFolder,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open \"${VaultRepository.INTRUDER_SNAPS_FOLDER}\" Folder")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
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
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange
            )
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
                        trimmed == VaultUiState.NOTES_FILTER_TOKEN ->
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
                    if (trimmed == VaultUiState.NOTES_FILTER_TOKEN) {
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
