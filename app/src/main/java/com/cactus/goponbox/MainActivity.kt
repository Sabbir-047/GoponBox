package com.cactus.goponbox

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import com.cactus.goponbox.data.db.VaultDatabase
import com.cactus.goponbox.data.repository.VaultRepository
import com.cactus.goponbox.ui.GoponBoxTheme
import com.cactus.goponbox.ui.VaultRootScreen
import com.cactus.goponbox.ui.VaultViewModel

/**
 * Primary entry activity for গোপনবক্স (GoponBox).
 *
 * Extends [FragmentActivity] for AndroidX BiometricPrompt compatibility, registers the SAF
 * [OpenDocument] contract before `onStart()`, enforces [WindowManager.LayoutParams.FLAG_SECURE],
 * preserves unlock state across SAF document picker handoffs, and locks + wipes `decrypted_temp`
 * on stop.
 */
class MainActivity : FragmentActivity() {

    internal var isLaunchingDocumentPicker: Boolean = false
        private set

    internal var isLaunchingExternalViewer: Boolean = false
        private set

    private val vaultRepository: VaultRepository by lazy {
        val database = VaultDatabase.getInstance(applicationContext)
        VaultRepository(
            context = applicationContext,
            vaultDao = database.vaultDao()
        )
    }

    internal val viewModel: VaultViewModel by viewModels {
        viewModelFactoryOverride ?: VaultViewModel.provideFactory(vaultRepository)
    }

    private val openDocumentLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { selectedUri ->
            onDocumentPickerResult(selectedUri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            isLaunchingDocumentPicker = savedInstanceState.getBoolean(KEY_LAUNCHING_PICKER, false)
            isLaunchingExternalViewer = savedInstanceState.getBoolean(KEY_LAUNCHING_VIEWER, false)
        }

        // Harden SurfaceFlinger window buffer against screenshots and recents previews.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        setContent {
            GoponBoxTheme {
                val uiState by viewModel.uiState.collectAsState()

                LaunchedEffect(uiState.pendingViewUri) {
                    val uri = uiState.pendingViewUri ?: return@LaunchedEffect
                    val mimeType = uiState.pendingViewMimeType ?: "*/*"
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        isLaunchingExternalViewer = true
                        startActivity(viewIntent)
                    } catch (_: ActivityNotFoundException) {
                        isLaunchingExternalViewer = false
                        viewModel.reportError(
                            "No installed app can open documents of type $mimeType."
                        )
                    } catch (t: Throwable) {
                        isLaunchingExternalViewer = false
                        viewModel.reportError(
                            t.message ?: "Unable to open decrypted document."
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
                    onImportClick = { launchOpenDocumentPicker() },
                    onOpenDocument = viewModel::requestOpenDocument,
                    onDeleteDocument = viewModel::deleteDocument,
                    onClearMessages = viewModel::clearMessages
                )
            }
        }
    }

    internal fun launchOpenDocumentPicker() {
        launchDocumentPickerSafely {
            openDocumentLauncher.launch(arrayOf("*/*"))
        }
    }

    internal fun launchDocumentPickerSafely(launchAction: () -> Unit) {
        try {
            isLaunchingDocumentPicker = true
            launchAction()
        } catch (t: Throwable) {
            isLaunchingDocumentPicker = false
            viewModel.reportError(
                t.message ?: "Unable to launch system document picker."
            )
        }
    }

    internal fun onDocumentPickerResult(selectedUri: Uri?) {
        isLaunchingDocumentPicker = false
        if (selectedUri != null) {
            viewModel.importDocument(selectedUri)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LAUNCHING_PICKER, isLaunchingDocumentPicker)
        outState.putBoolean(KEY_LAUNCHING_VIEWER, isLaunchingExternalViewer)
    }

    override fun onResume() {
        super.onResume()
        // ActivityResult callbacks execute before onResume(); clear transient guards defensively.
        isLaunchingDocumentPicker = false
        isLaunchingExternalViewer = false
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            when {
                isLaunchingDocumentPicker -> Unit
                isLaunchingExternalViewer -> {
                    isLaunchingExternalViewer = false
                }
                else -> viewModel.lockVault()
            }
        }
    }

    internal companion object {
        private const val KEY_LAUNCHING_PICKER = "state_launching_picker"
        private const val KEY_LAUNCHING_VIEWER = "state_launching_viewer"

        internal var viewModelFactoryOverride: ViewModelProvider.Factory? = null
    }
}
