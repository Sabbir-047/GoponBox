# Layer 5: MVVM State & Jetpack Compose Vault UI

**Branch:** `layer-5/mvvm-compose-ui`  
**Status:** `[x] Completed & Verified` (Verified on `2026-11-27`; awaiting merge approval to `main`)  
**Goal:** Deliver the reactive MVVM presentation layer, biometric lock gate, zero-permission SAF import flow, ephemeral `ACTION_VIEW` document dispatch, lifecycle temp-cache wipe, and spacious dark-themed Material 3 Jetpack Compose UI.

---

## 1. MVVM Architecture & State ([`VaultUiState.kt`](../app/src/main/java/com/cactus/goponbox/ui/VaultUiState.kt) & [`VaultViewModel.kt`](../app/src/main/java/com/cactus/goponbox/ui/VaultViewModel.kt))

- **`VaultUiState`:** Immutable state holding `isUnlocked`, `files`, `searchQuery`, `isImporting`, `activeFileId`, `errorMessage`, `statusMessage`, `pendingViewUri`, and `pendingViewMimeType`, with a computed `filteredFiles` property performing case-insensitive matching across `originalName` and `mimeType`.
- **`VaultViewModel`:**
  - Subscribes to `VaultRepository.observeVaultFiles()` inside `viewModelScope`.
  - Gates `importDocument`, `requestOpenDocument`, and `deleteDocument` behind `isUnlocked == true`.
  - `lockVault()` locks the vault, clears any pending viewer URI/MIME intent, and invokes `repository.clearTempDecryptedFiles()` to wipe ephemeral plaintext previews.
  - `requestOpenDocument(fileId)` decrypts to `cache/decrypted_temp` via `prepareTempDecryptedUri`, sets `pendingViewUri` + `pendingViewMimeType`, and resets cleanly via `consumePendingViewIntent()`.

---

## 2. Jetpack Compose UI & Lifecycle Hardening ([`VaultScreen.kt`](../app/src/main/java/com/cactus/goponbox/ui/VaultScreen.kt) & [`MainActivity.kt`](../app/src/main/java/com/cactus/goponbox/MainActivity.kt))

- **`MainActivity`:** Extends `FragmentActivity` for `BiometricPrompt` compatibility, preserves `WindowManager.LayoutParams.FLAG_SECURE` on the window surface, launches `ActivityResultContracts.OpenDocument()` for SAF imports, dispatches `Intent.ACTION_VIEW` with `Intent.FLAG_GRANT_READ_URI_PERMISSION`, and calls `viewModel.lockVault()` in `onStop()` when leaving the app (skipping configuration changes and immediate external viewer transitions).
- **Dark Slate / Emerald Compose Theme (`GoponBoxTheme`):**
  - **Locked Gate Screen:** Displays `"গোপনবক্স"`, hardware-backed encryption summary (`Keystore TEE • AES-256-GCM • FLAG_SECURE`), authentication error feedback, and `"Unlock with Biometrics"`.
  - **Unlocked Vault Screen:** Top bar with item counter and Lock action, search field (`"Search documents..."`), document cards with MIME pill and human-readable file size, decrypt/open spinner state, delete confirmation `AlertDialog`, and Extended FAB (`"+ Import Document"`).

---

## 3. Automated Test Verification (`VaultViewModelTest` & Full Suite)

Executed via `bash scripts/run_tests.sh` (`TEST-com.cactus.goponbox.ui.VaultViewModelTest.xml`):

| # | Test Case | Verified Behavior | Result |
| :---: | :--- | :--- | :---: |
| 1 | `vaultStartsLockedAndUnlocksOnAuthenticationSuccess` | Starts locked, records error on auth failure, unlocks cleanly on success | `PASS` (0.100s) |
| 2 | `importAndSearchFiltersDocumentsByNameAndMime` | Imports `NID_Card.pdf` & `Passport_Scan.png` and filters by filename and MIME | `PASS` (0.138s) |
| 3 | `requestOpenDocumentSetsPendingUriAndConsumeClearsIt` | Populates `pendingViewUri`/`pendingViewMimeType` and clears on consume | `PASS` (5.823s) |
| 4 | `lockedVaultBlocksImportAndOpenActions` | Blocks `importDocument` and `requestOpenDocument` while locked with error feedback | `PASS` (0.112s) |
| 5 | `lockVaultWipesDecryptedTempFilesAndResetsLockState` | Resets lock/pending state and wipes `decrypted_temp` while keeping `.dat` blobs intact | `PASS` (0.124s) |
| 6 | `deleteDocumentRemovesItemFromUiState` | Removes deleted document from `uiState.value.files` and deletes `.dat` blob | `PASS` (0.143s) |

**Full Suite Summary:** `VaultViewModelTest` (`6/6` in `6.443s`) + `VaultRepositoryTest` (`6/6` in `0.554s`) + `CryptoEngineTest` (`6/6` in `1.309s`) + `VaultDatabaseTest` (`6/6` in `0.564s`) = **`24/24` passed, `0` skipped, `0` failures, `0` errors** + `assembleDebug` `BUILD SUCCESSFUL` + KSP `VaultDatabase_Impl.kt` verified.
