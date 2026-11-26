# Layer 6: End-to-End Hardening & Release Verification

**Branch:** `layer-6/e2e-hardening-release`  
**Status:** `[x] Completed & Verified` (Verified on `2026-11-27`; awaiting merge approval to `main`)  
**Goal:** Harden cross-layer edge cases (duplicate filenames, empty files, lock/import races, and R8 release minification) and validate the complete application stack end-to-end.

---

## 1. Cross-Layer Hardening & Release Build Configuration

1. **Duplicate Filename Temp Isolation ([`VaultRepository.kt`](../app/src/main/java/com/cactus/goponbox/data/repository/VaultRepository.kt)):**
   - Ephemeral decrypted files are written to `cacheDir/decrypted_temp/<entity.id>/<sanitized_name>`, keeping the clean user-visible filename for external `FileProvider` viewers while preventing collisions or cross-item deletion when two vault entries share the same display name.
   - Decryption failure cleanup deletes both the partial file and its empty `<entity.id>` subdirectory.
2. **Lifecycle & State Reset Hardening ([`VaultViewModel.kt`](../app/src/main/java/com/cactus/goponbox/ui/VaultViewModel.kt)):**
   - `lockVault()` resets `isImporting = false`, `activeFileId = null`, and pending viewer URI/MIME state alongside wiping `cache/decrypted_temp`.
3. **R8 Release Minification & Resource Shrinking ([`app/build.gradle.kts`](../app/build.gradle.kts) & [`app/proguard-rules.pro`](../app/proguard-rules.pro)):**
   - Enabled `isMinifyEnabled = true` and `isShrinkResources = true` for `release` builds with explicit keep rules for Room entities/DAOs/`RoomDatabase`, AndroidX Biometric, Kotlin Coroutines, and source line numbers.
   - Verified `.\gradlew.bat testDebugUnitTest assembleRelease` (`lintVitalRelease`, `minifyReleaseWithR8`, `shrinkReleaseRes`, `assembleRelease`) passed with zero errors.

---

## 2. End-to-End Test Verification (`VaultEndToEndTest` & Full 30-Test Suite)

Executed via `bash scripts/run_tests.sh` (`TEST-com.cactus.goponbox.e2e.VaultEndToEndTest.xml`):

| # | Test Case | Verified End-to-End Scenario | Result |
| :---: | :--- | :--- | :---: |
| 1 | `fullVaultLifecycleUnlockImportSearchOpenLockAndReopen` | `MainActivity` `FLAG_SECURE`, unlock -> import -> search -> open -> lock wipe -> re-unlock & reopen | `PASS` (2.082s) |
| 2 | `duplicateFilenameImportsRemainIsolatedAndIndependentlyDeletable` | Two `Statement.pdf` imports remain isolated in `vault_blobs` and `decrypted_temp/<id>/` across open & delete | `PASS` (0.454s) |
| 3 | `emptyFileImportAndRoundTripSucceedsCleanly` | `0`-byte file encrypts with header + 16-byte GCM tag and decrypts cleanly | `PASS` (0.124s) |
| 4 | `corruptedBlobEndToEndFailsWithoutLeavingPlaintextTempFile` | Mutated `.dat` blob surfaces `errorMessage` with zero plaintext file left in `decrypted_temp` | `PASS` (0.153s) |
| 5 | `rapidLockUnlockCyclesLeaveCleanState` | 5 rapid unlock/open/lock cycles leave clean lock state, empty `decrypted_temp`, and intact `.dat` blobs | `PASS` (0.211s) |
| 6 | `manifestAndFileProviderSecurityInvariantsHold` | Verifies `allowBackup="false"`, non-exported `FileProvider`, and zero broad storage permissions | `PASS` (0.203s) |

**Full Release Verification Summary:**
- `VaultDatabaseTest`: `6/6` passed (`7.532s`)
- `CryptoEngineTest`: `6/6` passed (`2.348s`)
- `VaultRepositoryTest`: `6/6` passed (`0.944s`)
- `VaultViewModelTest`: `6/6` passed (`0.622s`)
- `VaultEndToEndTest`: `6/6` passed (`3.230s`)
- **Total:** **`30/30` passed, `0` skipped, `0` failures, `0` errors** + `assembleDebug` `BUILD SUCCESSFUL` + `assembleRelease` (R8) `BUILD SUCCESSFUL` + KSP `VaultDatabase_Impl.kt` verified.
