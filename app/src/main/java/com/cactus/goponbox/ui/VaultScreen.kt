package com.cactus.goponbox.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cactus.goponbox.R
import com.cactus.goponbox.data.db.VaultFileEntity
import com.cactus.goponbox.security.PinSecurityManager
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
    onSetVaultPin: (String, String) -> Unit = { _, _ -> },
    onRemoveVaultPin: () -> Unit = {},
    onConsumePinSettingsRequest: () -> Unit = {},
    onRequestBackupExport: (String, String) -> Unit = { _, _ -> },
    onRequestBackupImportPicker: () -> Unit = {},
    onConfirmBackupImport: (String) -> Unit = {},
    onCancelBackupImport: () -> Unit = {},
    onLockClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onImportClick: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onCloseViewer: () -> Unit = {},
    onOpenDocumentExternally: (String) -> Unit = {},
    onRestoreDocument: (String) -> Unit = {},
    onDeleteDocument: (String) -> Unit,
    onClearMessages: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (!uiState.isUnlocked) {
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
        } else {
            val viewerContent = uiState.activeViewerContent
            if (viewerContent != null) {
                InAppDocumentViewer(
                    content = viewerContent,
                    onClose = onCloseViewer,
                    onLockVault = onLockClick,
                    onOpenExternally = onOpenDocumentExternally
                )
            } else {
                UnlockedVaultScreen(
                    uiState = uiState,
                    onLockClick = onLockClick,
                    onSearchQueryChange = onSearchQueryChange,
                    onImportClick = onImportClick,
                    onOpenDocument = onOpenDocument,
                    onRestoreDocument = onRestoreDocument,
                    onDeleteDocument = onDeleteDocument,
                    onSetVaultPin = onSetVaultPin,
                    onRemoveVaultPin = onRemoveVaultPin,
                    onConsumePinSettingsRequest = onConsumePinSettingsRequest,
                    onRequestBackupExport = onRequestBackupExport,
                    onRequestBackupImportPicker = onRequestBackupImportPicker,
                    onConfirmBackupImport = onConfirmBackupImport,
                    onCancelBackupImport = onCancelBackupImport,
                    onClearMessages = onClearMessages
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
    onImportClick: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onRestoreDocument: (String) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onSetVaultPin: (String, String) -> Unit,
    onRemoveVaultPin: () -> Unit,
    onConsumePinSettingsRequest: () -> Unit,
    onRequestBackupExport: (String, String) -> Unit,
    onRequestBackupImportPicker: () -> Unit,
    onConfirmBackupImport: (String) -> Unit,
    onCancelBackupImport: () -> Unit,
    onClearMessages: () -> Unit
) {
    var pendingDeleteTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    var pendingRestoreTarget by remember { mutableStateOf<VaultFileEntity?>(null) }
    var showPinSecurityDialog by remember { mutableStateOf(false) }
    var showBackupRestoreDialog by remember { mutableStateOf(false) }
    val filteredFiles = uiState.filteredFiles

    LaunchedEffect(uiState.openPinSettingsRequested) {
        if (uiState.openPinSettingsRequested) {
            showPinSecurityDialog = true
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
                        Column {
                            Text(
                                text = "গোপনবক্স",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${uiState.files.size} encrypted document${if (uiState.files.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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
                    IconButton(onClick = { showPinSecurityDialog = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = if (uiState.isPinConfigured) {
                                "Manage Vault PIN"
                            } else {
                                "Set Vault PIN"
                            },
                            tint = if (uiState.isPinConfigured) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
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
            ExtendedFloatingActionButton(
                onClick = {
                    if (!uiState.isImporting && !uiState.isRestoring && !uiState.isBackingUp && !uiState.isRestoringBackup) {
                        onImportClick()
                    }
                },
                containerColor = Emerald500,
                contentColor = Emerald950,
                icon = {
                    if (uiState.isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Emerald950
                        )
                    } else {
                        Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                    }
                },
                text = {
                    Text(
                        text = if (uiState.isImporting) "Encrypting..." else "Import Document",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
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
                placeholder = { Text("Search documents...") },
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

            val feedbackText = uiState.errorMessage
                ?: uiState.statusMessage
                ?: if (uiState.isBackingUp) "Encrypting & writing .gbox backup..." else null
            val isErrorFeedback = uiState.errorMessage != null
            if (!feedbackText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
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

            Spacer(modifier = Modifier.height(14.dp))

            if (filteredFiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (uiState.files.isEmpty()) {
                                "Your vault is empty"
                            } else {
                                "No documents match \"${uiState.searchQuery}\""
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (uiState.files.isEmpty()) {
                                "Tap \"Import Document\" to move a file into the AES-256-GCM vault."
                            } else {
                                "Try another filename or MIME type keyword."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredFiles, key = { it.id }) { file ->
                        VaultDocumentCard(
                            file = file,
                            isBusy = uiState.activeFileId == file.id,
                            onOpenClick = { onOpenDocument(file.id) },
                            onRestoreClick = { pendingRestoreTarget = file },
                            onDeleteClick = { pendingDeleteTarget = file }
                        )
                    }
                }
            }
        }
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
            title = { Text("Delete encrypted document?") },
            text = {
                Text(
                    "\"${target.originalName}\" and its encrypted vault blob will be permanently deleted."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteDocument(target.id)
                        pendingDeleteTarget = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showPinSecurityDialog) {
        VaultPinSecurityDialog(
            isPinConfigured = uiState.isPinConfigured,
            onDismiss = { showPinSecurityDialog = false },
            onSavePin = { newPin, confirmPin ->
                onSetVaultPin(newPin, confirmPin)
                showPinSecurityDialog = false
            },
            onRemovePin = {
                onRemoveVaultPin()
                showPinSecurityDialog = false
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
private fun VaultPinSecurityDialog(
    isPinConfigured: Boolean,
    onDismiss: () -> Unit,
    onSavePin: (String, String) -> Unit,
    onRemovePin: () -> Unit
) {
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    val clearAndDismiss = {
        newPin = ""
        confirmPin = ""
        localError = null
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = clearAndDismiss,
        title = {
            Text(if (isPinConfigured) "Manage Vault PIN" else "Set Custom Vault PIN")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (isPinConfigured) {
                            "PIN Active • PBKDF2 + Keystore AES-256-GCM"
                        } else {
                            "Optional 4–6 Digit Vault Unlock PIN"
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
                    label = { Text("New PIN (4–6 digits)") },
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
                    label = { Text("Confirm PIN") },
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
                        else -> {
                            val pin = newPin
                            val confirm = confirmPin
                            newPin = ""
                            confirmPin = ""
                            localError = null
                            onSavePin(pin, confirm)
                        }
                    }
                }
            ) {
                Text(
                    text = if (isPinConfigured) "Update PIN" else "Save PIN",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isPinConfigured) {
                    TextButton(
                        onClick = {
                            newPin = ""
                            confirmPin = ""
                            localError = null
                            onRemovePin()
                        }
                    ) {
                        Text("Remove PIN", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = clearAndDismiss) {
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
    onRestoreClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Card(
        onClick = onOpenClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                    imageVector = Icons.Rounded.Description,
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
                    maxLines = 1,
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
                            text = shortMimeLabel(file.mimeType),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = formatReadableSize(file.fileSizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 10.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                IconButton(onClick = onOpenClick) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = "View ${file.originalName} in-app",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onRestoreClick) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Restore ${file.originalName} to device",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete ${file.originalName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
