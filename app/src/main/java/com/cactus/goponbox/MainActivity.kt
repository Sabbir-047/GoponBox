package com.cactus.goponbox

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.ui.GoponBoxTheme
import com.cactus.goponbox.ui.VaultRootScreen
import com.cactus.goponbox.ui.VaultViewModel

/**
 * Primary entry activity for গোপনবক্স (GoponBox).
 *
 * Extends [FragmentActivity] for AndroidX BiometricPrompt compatibility, enforces
 * [WindowManager.LayoutParams.FLAG_SECURE] on the window surface, and wipes ephemeral
 * `decrypted_temp` previews when the activity stops.
 */
class MainActivity : FragmentActivity() {

    private var launchingExternalViewer: Boolean = false

    private val vaultRepository: VaultRepository by lazy {
        val database = VaultDatabase.getInstance(applicationContext)
        VaultRepository(
            context = applicationContext,
            vaultDao = database.vaultDao()
        )
    }

    private val viewModel: VaultViewModel by viewModels {
        VaultViewModel.provideFactory(vaultRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Harden SurfaceFlinger window buffer against screenshots and recents previews.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        setContent {
            GoponBoxTheme {
                val uiState by viewModel.uiState.collectAsState()

                val openDocumentLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { selectedUri ->
                    if (selectedUri != null) {
                        viewModel.importDocument(selectedUri)
                    }
                }

                LaunchedEffect(uiState.pendingViewUri) {
                    val uri = uiState.pendingViewUri ?: return@LaunchedEffect
                    val mimeType = uiState.pendingViewMimeType ?: "*/*"
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        launchingExternalViewer = true
                        startActivity(viewIntent)
                    } catch (_: ActivityNotFoundException) {
                        launchingExternalViewer = false
                        viewModel.reportViewerError(
                            "No installed app can open documents of type $mimeType."
                        )
                    } finally {
                        viewModel.consumePendingViewIntent()
                    }
                }

                VaultRootScreen(
                    uiState = uiState,
                    onUnlockClick = { viewModel.authenticate(this@MainActivity) },
                    onLockClick = { viewModel.lockVault() },
                    onSearchQueryChange = viewModel::updateSearchQuery,
                    onImportClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
                    onOpenDocument = viewModel::requestOpenDocument,
                    onDeleteDocument = viewModel::deleteDocument,
                    onClearMessages = viewModel::clearMessages
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            if (launchingExternalViewer) {
                launchingExternalViewer = false
            } else {
                viewModel.lockVault()
            }
        }
    }
}
