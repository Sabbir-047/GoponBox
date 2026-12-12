<div align="center">

<img src="docs/images/hero-banner.png" alt="গোপনবক্স — GoponBox Hero Banner" width="100%" />

# 🔐 গোপনবক্স — GoponBox

**Hardware-Backed Zero-Trust Encrypted Document Vault for Android**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android SDK](https://img.shields.io/badge/Android_SDK-26%E2%80%9335-3DDC84?style=for-the-badge&logo=android&logoColor=black)](https://developer.android.com/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Encryption](https://img.shields.io/badge/Crypto-AES--256--GCM-0F766E?style=for-the-badge&logo=letsencrypt&logoColor=white)](https://developer.android.com/privacy-and-security/cryptography)
[![Keystore](https://img.shields.io/badge/Android_Keystore-TEE_Backed-F59E0B?style=for-the-badge&logo=arm&logoColor=black)](https://developer.android.com/privacy-and-security/keystore)
[![Offline](https://img.shields.io/badge/Network-100%25_Offline-10B981?style=for-the-badge)](#)

</div>

---

## 📱 Product Showcase

<div align="center">

<img src="docs/images/mockups-showcase.png" alt="গোপনবক্স — GoponBox UI Showcase" width="100%" />

| 🔐 Secure Lock & Bio-Key | 🗂️ Encrypted Vault Dashboard | 👁️ Zero-Leak In-App Viewer |
| :--- | :--- | :--- |
| Native `BiometricPrompt` sheet, 4–6 digit `PBKDF2` Vault PIN / Decoy PIN keypad, or camouflaged Calculator lock screen (`<PIN>=`). | Minimal Home header with top-bar **Grid/List toggle**, **Lock Vault**, and far top-right **Local User Profile** button; symmetric `All` category & folder overview; **Images / Videos / Audio / Documents / Notes** drill-down cards (2-column RAM thumbnails or List view); folder rename/delete; compact icon-only FABs; **Restore**; and **Move to Bin**. | Self-contained dark viewer with instant loading sheet, `MediaDecodeOptimizer` image downsampling, lazy page-by-page `PdfRenderer`, UTF-8 text/notes, and audio/video with `FLAG_SECURE` screen protection. |

</div>

---

## 🛡️ Security Architecture & Capabilities

**গোপনবক্স (GoponBox)** enforces **defense-in-depth at the Android OS layer** with zero network permissions, zero storage permissions (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE` are never declared), and hardware-isolated cryptography:

### 1. Core Security & Cryptography
- 🔐 **Hardware-Backed `AndroidKeyStore` (`AES-256-GCM`)**: Generates and isolates the master symmetric key (`goponbox_master_aes_key`) inside the device Trusted Execution Environment (TEE). `CryptoEngine` streams files chunk-by-chunk with a fresh random `12-byte` IV per blob and `128-bit` GCM authentication tags into app-private storage (`filesDir/vault_blobs/<uuid>.dat`). After import completes, source cleanup attempts `DocumentsContract.deleteDocument()` or an Android 11+ `MediaStore.createDeleteRequest` prompt; restoring streams decrypted bytes directly to `ACTION_CREATE_DOCUMENT`.
- 🔑 **`PBKDF2` Vault PIN, Brute-Force Lockout & Decoy Vault PIN**: Combines `BiometricPrompt` (`BIOMETRIC_STRONG | DEVICE_CREDENTIAL` on API 30+) with an optional 4–6 digit Primary Vault PIN and distinct **Decoy Vault PIN** stored in `filesDir/vault_pin.dat` sealed by Keystore `AES-256-GCM` (avoiding deprecated `EncryptedSharedPreferences`). Digests use `PBKDF2WithHmacSHA256` (`120,000` default / `100,000` minimum iterations, independent `16-byte` random salts, constant-time `MessageDigest.isEqual`) and enforce a `30s` cooldown after `5` consecutive failures. Unlocking with the Decoy PIN isolates Room queries, folders, captures, break-in logs, and `.gbox` exports via `isDecoy` scoping so primary data remains hidden and primary security settings stay inaccessible.
- 🧳 **Offline Encrypted `.gbox` Backup & Restore (`VaultBackupManager`)**: Exports active items only (`deletedAt == null`, scoped by `isDecoy`) as a portable binary `.gbox` archive (`"GBOX"` magic header + `0x01` version + `16-byte` salt + `12-byte` IV + `AES-256-GCM` 128-bit authenticated payload over an in-memory ZIP containing `manifest.json` and document bytes) using a key derived via `PBKDF2WithHmacSHA256` (`100,000` iterations) without writing plaintext to `cacheDir` or using cloud services (keeping Recycle Bin items excluded from backups).
- 📦 **Sandbox Isolation & Backup Opt-Out**: `vault.db` stores metadata only inside the app UID sandbox, while `android:allowBackup="false"` and `android:fullBackupContent="false"` disable cloud and ADB app backups.

### 2. Anti-Snooping, Camouflage & Break-In Detection
- 🙈 **Live Screen Protection (`FLAG_SECURE`) Toggle**: Protects `MainActivity` and secure overlays (`PrivateCameraDialog`, `LocalUserProfileDialog`, `RecycleBinDialog`) against screenshots, screen recording, and Recent Apps thumbnails by default. In primary unlocked mode (`!isDecoySession`), users can toggle screen protection live inside **Local User Profile → Security & Vault PIN** for presentations or screen-mirroring without cluttering the Home header.
- 🧮 **Calculator Disguise (`<activity-alias>` + `CalculatorEngine`)**: Switches launcher branding between `.VaultLauncherAlias` (default `গোপনবক্স`) and `.CalculatorLauncherAlias` (`"Calculator"`) via `PackageManager.setComponentEnabledSetting(..., PackageManager.DONT_KILL_APP)` while keeping `.MainActivity` continuously enabled. Locking displays a functional `BigDecimal` calculator (`+`, `-`, `×`, `÷`, decimals, `C`, `⌫`, `=`) that attempts Primary/Decoy unlock via `submitPin` when pure 4–6 digits are entered before `=`, suppresses vault error banners during normal calculations, and still enforces cooldown lockouts.
- 📵 **Face-Down Panic Lock (`FaceDownPanicEvaluator`)**: Monitors `Sensor.TYPE_ACCELEROMETER` while unlocked (except during system file/permission dialogs) and requires a non-face-down orientation prior to triggering on face-down orientation (`z < -8.5f && abs(x) < 4.5f && abs(y) < 4.5f`), immediately locking the vault and clearing active viewers and ephemeral caches.
- 🕵️ **Break-In Audit Log & Dedicated `Intruder Snaps` Folder**: Records every failed PIN attempt (keypad and calculator modes alike) into Room table `break_in_logs` (`BreakInLogEntity` with `timestamp`, `consecutiveFailures`, `triggeredLockout`, `vaultFileId`). When opt-in **Intruder Selfie (3 Failed PINs)** is enabled (`CAMERA` runtime permission granted), `IntruderSnapCapturer` silently triggers every `3` consecutive wrong PINs via `CameraSelector.DEFAULT_FRONT_CAMERA` + `ImageCapture`, extracts JPEG bytes in memory, encrypts `Intruder_Snap_YYYYMMDD_HHmmss.jpg` strictly into the dedicated **`"Intruder Snaps"`** folder (`isDecoy = false`), and links it to the audit log for review under **Local User Profile → Break-In Audit Log**.

### 3. Zero-Leak Viewer, Recycle Bin, Profile Hub, Filter Chips & No-Trace Camera
- 📸 **Zero-Gallery Private Camera (`PrivateCameraCapture`)**: Declares optional hardware camera support (`android.hardware.camera`, `android:required="false"`) and `CAMERA` runtime permission only. `PrivateCameraDialog` (`PreviewView` + `ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY`, lens switch, flash toggle) extracts JPEG bytes from `ImageProxy` plane 0 via `ImageProxyByteExtractor`, unconditionally closes `ImageProxy` in `finally`, encrypts `Private_Photo_YYYYMMDD_HHmmss.jpg` directly via `VaultRepository.importDecryptedBytes()` (inheriting real selected folders while ignoring virtual filter tokens and respecting primary/decoy isolation), zeroes transient plaintext arrays, and never invokes `OutputFileOptions`, `MediaStore`, `DCIM/`, or `cacheDir`.
- 👁️ **Zero-Leak In-App Viewer & Performance (`InAppDocumentViewer`, `MediaDecodeOptimizer`)**: Opens an instant preview loading sheet (`isLoadingPreview`) immediately while AES-256-GCM decryption runs asynchronously on `Dispatchers.IO`, downsamples high-resolution images off the main thread via `MediaDecodeOptimizer` (`inJustDecodeBounds = true` + power-of-two `inSampleSize` bounded to `2048px`), and renders multi-page PDFs lazily page-by-page (`PdfRenderer`) instead of decoding all pages upfront — clearing memory buffers and `cacheDir/viewer_ephemeral/` on viewer close or `lockVault()`.
- 🗑️ **30-Day Encrypted Recycle Bin**: Soft-deleted documents and notes set `deletedAt` under non-destructive Room schema `version = 7` (`MIGRATION_6_7`) while keeping encrypted `.dat` blobs inside `filesDir/vault_blobs` (`0..30` days remaining countdown via `remainingTrashDays`). Items in the Recycle Bin are scoped by `isDecoy`, excluded from active Home lists and `.gbox` exports, protected against duplicate resurrection during orphan-blob recovery, support one-tap **Restore** or permanent **Delete Forever** / **Empty Bin**, and auto-purge cleanly upon vault unlock once 30 days have elapsed.
- 👤 **Full-Screen Local User Profile Hub, Home Media Filter Chips & Orphan Recovery**: Features a clean Home top bar with top-right **Grid/List toggle**, **Lock Vault**, and **Local User Profile** buttons, compact icon-only floating action buttons (`Private Camera`, `New Note`, `Import Document`), horizontal **All**, **Images**, **Videos**, **Audio**, **Documents**, **Notes**, and folder filter chips (where virtual filter tokens never write to Room), standalone `vault_folders` creation with rename/delete support, AES-256-GCM encrypted notes, non-destructive Room migrations (`MIGRATION_1_2` through `MIGRATION_6_7`, `version = 7`), and automatic recovery (`recoverOrphanedBlobs()`) of untracked `.dat` blobs on unlock. Inside the full-screen **Local User Profile** view, grouped cards organize **SECURITY & VAULT PIN**, **BREAK-IN AUDIT LOG**, and **VAULT STORAGE & FOLDERS** (`Intruder Snaps Folder`, `Offline Backup (.gbox)`, and the dedicated **30-Day Recycle Bin** sheet).
- 🗂️ **Top-Bar Grid / List Switcher & Symmetric `All` Category Overview (`MediaDecodeOptimizer`, `VaultUiState`)**: Persists Home layout mode (`isGridView`) via `SharedPreferences`. When `All` is active with an empty search query, `VaultScreen` renders uniform, equal-height **Images**, **Videos**, **Audio**, **Documents**, **Notes**, and **Folder** overview cards (`132.dp` in 2-column Grid View / `72.dp` in List View) with folder rename/delete actions; selecting any category card/chip or typing a search query drills cleanly into equal-height preview cards (`196.dp`) backed by RAM-only `360px` image and page-`0` PDF thumbnails (`MediaDecodeOptimizer`), immediately evicting `gridThumbnails` and `gridNotePreviews` on List View switch or `lockVault()` without writing thumbnails to disk.

---

## 🧩 Format Compatibility Matrix

| Category | Formats / MIME Types | Rendering Strategy | Leak-Prevention Guarantee |
| :--- | :--- | :--- | :--- |
| 🖼️ **Images & Intruder/Camera Snaps** | `image/*` (`.jpg`, `.jpeg`, `.png`, `.webp`, `.gif`, `.bmp`, `.heic`) | **Native In-App** (`MediaDecodeOptimizer` `inSampleSize` downsampling → `ImageBitmap`, pinch-to-zoom & double-tap reset) | Instant loading sheet while decrypting on `Dispatchers.IO`; decrypted byte arrays zeroed in `finally` and on lock. |
| 📄 **PDF Documents** | `application/pdf` (`.pdf`) | **Native In-App** (Lazy page-by-page `PdfRenderer`, Page `X` of `Y` controls & pinch zoom) | Backed by private `cacheDir/viewer_ephemeral/` (`ParcelFileDescriptor`); excluded from `FileProvider` and wiped immediately on dispose or `onStop()`. |
| 📝 **Text, Code & Notes** | `text/*`, `application/json`, `application/xml`, `.txt`, `.md`, `.csv`, `.log` | **Native In-App** (`SelectionContainer`, line/size info, in-viewer **Edit** for notes) | Decoded in RAM (capped at `512 KB` / `200K` chars); transient UTF-8 byte arrays zeroed after encryption/decode. |
| 🎵 **Audio & Video** | `audio/*`, `video/*` (`.mp3`, `.wav`, `.m4a`, `.aac`, `.ogg`, `.mp4`, `.mkv`, `.webm`) | **Native In-App** (`ByteArrayMediaDataSource` → `MediaPlayer` + `SurfaceView`, Play/Pause & seek) | Streamed directly from memory without writing media files to disk; player released and byte buffer zeroed on dispose. |
| 📦 **Archives, Office & Apps** | `.zip`, `.rar`, `.docx`, `.xlsx`, `.pptx`, `.apk`, unknown binaries | **External-Sandbox Fallback** (Encrypted metadata card + opt-in **Open with External App**) | Zero decryption on tap; decrypts only if explicitly exported to scoped `cacheDir/decrypted_temp/` (`FileProvider`), automatically purged on lock. |

---

## 🏗️ Architecture & Scoped Storage Lifecycle

<div align="center">

<img src="docs/images/architecture-diagram.png" alt="গোপনবক্স — GoponBox Architecture and Threat Model Diagram" width="100%" />

</div>

### How Scoped Storage & Memory-Only Flows Work Together

1. **Zero-Storage-Permission Ingestion & No-Trace Capture**: `VaultRepository.importDocument()` streams SAF `content://` URIs (`Dispatchers.IO`) and `PrivateCameraCapture` / `VaultRepository.createEncryptedNote()` pass in-memory bytes into `CryptoEngine`, writing `[Version + 12-byte IV || AES-256-GCM Ciphertext + Tag]` into `filesDir/vault_blobs/<uuid>.dat` and committing Room `version = 7` metadata (`vault_files` with `deletedAt`, `vault_folders`, `break_in_logs`).
2. **Verified Source Cleanup & Auto-Lock Guards**: SAF source removal runs only after `.dat` integrity and Room persistence succeed; `MainActivity` guards SAF pickers, restore pickers, MediaStore delete requests, and runtime `CAMERA` permission prompts via `isLaunchingDocumentPicker` / `isLaunchingSystemDialog` so `onStop()` does not lock the vault during OS dialogs, while locking immediately on backgrounding or face-down trigger.
3. **Volatile RAM & Isolated Ephemeral Sandbox**:
   - **Images, Text, Notes & Audio/Video** use RAM-only `decryptDocumentBytes()`; `ByteArrayMediaDataSource` streams media directly from memory.
   - **PDFs** open inside `cacheDir/viewer_ephemeral/`, omitted from `res/xml/file_paths.xml` so no `FileProvider` URI can ever be shared.
   - **External Fallback & Restore / `.gbox` Export**: `file_paths.xml` exposes **only** `cacheDir/decrypted_temp/` for opt-in external opening; restores and `.gbox` archives stream directly to `ACTION_CREATE_DOCUMENT`.

---

## 🛠️ Tech Stack & Specifications

| Domain | Technology / Version |
| :--- | :--- |
| **Language** | Kotlin `2.0.21` (JVM 17) |
| **UI Framework** | Jetpack Compose (`androidx.compose:compose-bom:2024.10.01`, Material 3, Material Icons Extended) |
| **Architecture** | MVVM (`lifecycle-viewmodel-compose:2.8.7`, `StateFlow`) |
| **Cryptography** | Android Keystore (`AES/GCM/NoPadding`, 256-bit) + `PBKDF2WithHmacSHA256` (`120,000` iter PIN / `100,000` iter `.gbox`) |
| **Authentication** | `androidx.biometric:biometric:1.1.0` + `PinSecurityManager` (Primary & Decoy PINs) |
| **Camera Capture** | CameraX `1.4.2` (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`) |
| **Database** | Room `2.8.0` via KSP `2.0.21-1.0.27` (Schema `v7`, non-destructive `MIGRATION_1_2`..`MIGRATION_6_7`) |
| **Concurrency** | `kotlinx-coroutines-android:1.9.0` (`Dispatchers.IO` / `Main`) |
| **Build & SDK** | Gradle `8.9`, AGP `8.7.2`, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35` |

---

## 🚀 Local Build, Test & Run Instructions

### Prerequisites

- **JDK 17** (`JAVA_HOME` pointing to JDK 17)
- **Android SDK Platform 35** (`ANDROID_HOME` configured with Build-Tools & Platform-Tools)
- **Android Studio** or **Git Bash / Terminal**

### 1. Verify Environment & Build Tools

```bash
bash scripts/check_env.sh
```

### 2. Run Unit, Migration & End-to-End Tests (`103` Automated Tests)

`bash scripts/run_tests.sh` runs all **103 automated JVM/Robolectric tests across 12 suites** (`VaultDatabaseTest`, `VaultRepositoryTest`, `VaultEndToEndTest`, `CalculatorEngineTest`, `CryptoEngineTest`, `FaceDownPanicEvaluatorTest`, `LauncherDisguiseManagerTest`, `MediaDecodeOptimizerTest`, `PinSecurityManagerTest`, `PrivateCameraCaptureTest`, `VaultBackupManagerTest`, `VaultViewModelTest`), builds the debug APK (`assembleDebug`), verifies KSP generation of `VaultDatabase_Impl`, and checks core JUnit XML reports (`VaultDatabaseTest`, `CryptoEngineTest`, `VaultRepositoryTest`, `VaultViewModelTest`, `VaultEndToEndTest`):

```bash
# Run full test suite, KSP check, XML verification, and assembleDebug
bash scripts/run_tests.sh

# Or run JVM unit & E2E tests directly via Gradle
./gradlew test
```

> On Windows PowerShell / CMD, replace `./gradlew` with `.\gradlew.bat` or execute `scripts/run_tests.sh` via Git Bash.
> Test XML reports are written to `app/build/test-results/testDebugUnitTest/`.

### 3. Build & Install the Debug / Release APK

```bash
# Build debug APK cleanly
./gradlew assembleDebug

# Build minified release APK cleanly (R8/ProGuard verification)
./gradlew assembleRelease

# Optional: build, install to a connected ADB device/emulator, and tail logcat
bash scripts/build_and_watch.sh --watch
```

**Compiled Output Artifacts:**

- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **Release APK (unsigned unless keystore configured):** `app/build/outputs/apk/release/`
- **HTML Test Report:** `app/build/reports/tests/testDebugUnitTest/index.html`

---

## ⚠️ Honest Security Boundaries

- **JVM/Robolectric vs. Hardware TEE Execution**: Automated tests validate `CryptoEngine` `AES-256-GCM` framing, `PBKDF2` derivation/lockouts, Room `v1`–`v7` migrations, `.gbox` round-trips, ViewModel isolation guards, and `MainActivity` window flags/lifecycles using Robolectric and JCE `SecretKey` providers; hardware `AndroidKeyStore` TEE backing and physical CameraX sensor pipelines are exercised on Android devices.
- **Application-Level Memory Hygiene**: Clearing sensitive arrays via `ByteArray.fill(0)` / `CharArray.fill('\u0000')` minimizes plaintext lifetimes in the managed heap rather than providing OS kernel memory pinning (`mlock`), since ART garbage collection can copy objects before zeroing.
- **Launcher Camouflage Scope**: `LauncherDisguiseManager` swaps home-screen icons and labels between `.VaultLauncherAlias` and `.CalculatorLauncherAlias`; standard Android System App Info and package inspection continue to identify the installed package (`com.cactus.goponbox`).

---

## 📚 Documentation & Project History

- [`PLAN.md`](PLAN.md) — Architectural blueprint & incremental engineering plan
- [`PROGRESS.md`](PROGRESS.md) — Milestone tracking & verification log
- [`docs/LAYER_0.md`](docs/LAYER_0.md) – [`docs/LAYER_6.md`](docs/LAYER_6.md) — Layer-by-layer architecture notes (`Layers 0–6`, custom launcher branding, `PBKDF2` Primary & Decoy PIN security, zero-leak viewer with `MediaDecodeOptimizer` + lazy PDF decoding, offline `.gbox` backup/restore, encrypted notes & standalone folders with rename/delete, Room `v1–v7` non-destructive migrations, 30-day encrypted Recycle Bin, orphan blob recovery, face-down panic lock, live `FLAG_SECURE` toggle, calculator disguise, zero-gallery CameraX capture, break-in audit log + `"Intruder Snaps"` folder, Home media filter chips, full-screen Local User Profile hub, and top-bar Grid/List toggle with symmetric `All` category overview grid + RAM-only thumbnails on `main`)
