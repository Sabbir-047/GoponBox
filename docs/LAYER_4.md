# Layer 4: Zero-Permission SAF Storage, Vault Repository & Biometric Gate

**Branch:** `layer-4/saf-storage-biometric`  
**Status:** `[x] Completed & Verified` (Verified on `2026-11-26`; awaiting merge approval to `main`)  
**Goal:** Connect Room metadata (`VaultDao`), AES-256-GCM stream encryption (`CryptoEngine`), OS-sandboxed internal storage (`filesDir/vault_blobs` and `cacheDir/decrypted_temp`), `FileProvider` URI sharing, and `BiometricPrompt` authentication without requesting broad storage permissions.

---

## 1. Sandbox Storage Layout & Repository ([`VaultRepository.kt`](../app/src/main/java/com/cactus/goponbox/data/repository/VaultRepository.kt))

| Directory | Path | Contents & OS Protection |
| :--- | :--- | :--- |
| **Encrypted Blobs** | `context.filesDir/vault_blobs/<uuid>.dat` | AES-256-GCM encrypted files inside UID-isolated app-private storage (`rwx------`); never exposed via `FileProvider`. |
| **Temp Previews** | `context.cacheDir/decrypted_temp/<sanitized_name>` | Ephemeral plaintext copies written strictly for viewing via `FileProvider` (`${applicationId}.fileprovider`); wiped via `clearTempDecryptedFiles()` and on item deletion. |

### Repository Guarantees
- `importFromUri(uri, displayNameOverride)`: Resolves `OpenableColumns.DISPLAY_NAME` and MIME type via `ContentResolver`, streams plaintext through `CryptoEngine.encryptStream` on `Dispatchers.IO`, counts exact streamed bytes, inserts `VaultFileEntity` into Room, and deletes any partial `.dat` file if an exception occurs.
- `prepareTempDecryptedUri(fileId)`: Sanitizes the output filename, enforces canonical directory confinement inside `cache/decrypted_temp`, decrypts via `CryptoEngine.decryptStream` (deleting any partial temp file on tamper/auth failure), and returns a scoped `FileProvider` `Uri`.
- `deleteVaultFile(fileId)`: Deletes the `.dat` blob, any matching temp file in `decrypted_temp`, and the Room record.
- `clearTempDecryptedFiles()`: Wipes `cache/decrypted_temp` without touching `filesDir/vault_blobs`.

---

## 2. Biometric Gate ([`BiometricAuthManager.kt`](../app/src/main/java/com/cactus/goponbox/security/BiometricAuthManager.kt))

- Wraps `BiometricManager` and `BiometricPrompt` with sealed outcomes:
  - `BiometricAuthResult.Authenticated`
  - `BiometricAuthResult.Error(errorCode, message)`
  - `BiometricAuthResult.Cancelled`
  - `BiometricAuthResult.Unavailable(reason)`
- Uses `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` on Android 11+ (API 30+) and `BIOMETRIC_STRONG` with negative button fallback on API 26–29.

---

## 3. Automated Test Verification (`VaultRepositoryTest` & Full Suite)

Executed via `bash scripts/run_tests.sh` (`TEST-com.cactus.goponbox.data.repository.VaultRepositoryTest.xml`):

| # | Test Case | Verified Behavior | Result |
| :---: | :--- | :--- | :---: |
| 1 | `importAndDecryptRoundTripPreservesMetadataAndContent` | Imports via `ContentResolver`, persists Room metadata + `.dat` blob, decrypts to `decrypted_temp`, verifies `FileProvider` registration and exact bytes | `PASS` (0.107s) |
| 2 | `importMissingOrUnreadableUriFailsCleanlyWithoutOrphanedRow` | Fails cleanly on unreadable URI with zero DB rows and zero leftover `.dat` blobs | `PASS` (4.410s) |
| 3 | `deleteVaultFileRemovesDbRowEncryptedBlobAndTempFile` | Removes DB record, `.dat` blob, and matching `decrypted_temp` file | `PASS` (0.161s) |
| 4 | `clearTempDecryptedFilesWipesCacheWithoutTouchingVaultBlobs` | Clears `decrypted_temp` while keeping `vault_blobs` and DB metadata intact | `PASS` (0.086s) |
| 5 | `prepareTempDecryptedUriForMissingIdReturnsFailure` | Returns `Result.failure` with no temp files created for unknown `fileId` | `PASS` (0.091s) |
| 6 | `tamperedVaultBlobFailsDecryptionCleanly` | Mutated `.dat` blob returns `Result.failure` and cleans up any partial temp file | `PASS` (0.076s) |

**Full Suite Summary:** `VaultRepositoryTest` (`6/6` in `4.931s`) + `CryptoEngineTest` (`6/6` in `2.039s`) + `VaultDatabaseTest` (`6/6` in `0.521s`) = **`18/18` passed, `0` skipped, `0` failures, `0` errors** + `assembleDebug` `BUILD SUCCESSFUL` + KSP `VaultDatabase_Impl.kt` verified.
