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
| Native `BiometricPrompt` sheet paired with a custom 4–6 digit `PBKDF2` Vault PIN keypad and brute-force cooldown. | Encrypted document cards (`PDF`, `IMAGE`, `TEXT`) with `AES-256-GCM` lock status, **View**, **Restore**, **Delete**, and **Import** actions. | Self-contained dark viewer for PDFs, zoomable images, UTF-8 text, and audio/video with `FLAG_SECURE` screen protection. |

</div>

---

## 🛡️ Security Features

Most consumer "file locker" apps merely hide files inside shared folders or rename extensions on `/sdcard/`, leaving plaintext data exposed over USB, ADB, or broad storage queries. **গোপনবক্স (GoponBox)** enforces **defense-in-depth at the Android OS layer**:

- 🔐 **Hardware-Backed `AndroidKeyStore` (`AES-256-GCM`)**: Generates and isolates the master symmetric key (`goponbox_master_aes_key`) inside the device **Trusted Execution Environment (TEE)**. `CryptoEngine` streams files chunk-by-chunk with a fresh random `12-byte` IV per blob and `128-bit` GCM authentication tags—zero plaintext touches disk at rest.
- 🔑 **`PBKDF2` Custom Vault PIN & Biometrics**: Combines `androidx.biometric.BiometricPrompt` (`BIOMETRIC_STRONG | DEVICE_CREDENTIAL` on API 30+) with an optional 4–6 digit numeric Vault PIN derived via `PBKDF2WithHmacSHA256` (`120,000` iterations, unique `16-byte` `SecureRandom` salt, constant-time `MessageDigest.isEqual`). PIN state and attempt counters live inside `filesDir/vault_pin.dat` encrypted by Keystore AES-256-GCM (avoiding deprecated `EncryptedSharedPreferences`), enforcing a `30s` cooldown after `5` consecutive wrong PIN attempts.
- 🗂️ **Zero-Permission SAF Import, Source Removal & Safe Restore**: Ingests files via Storage Access Framework (`OpenDocument`) with **zero storage permissions** (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE` are never declared). After verifying the `.dat` blob and Room metadata commit, the original source is removed via `DocumentsContract.deleteDocument` or Android 11+ `MediaStore.createDeleteRequest` confirmation. Restoring streams decrypted bytes straight to `ACTION_CREATE_DOCUMENT` without staging plaintext on external storage.
- 🙈 **Screen Capture & Recents Shield (`FLAG_SECURE`)**: Applies `WindowManager.LayoutParams.FLAG_SECURE` in `MainActivity.onCreate()`, preventing screenshots, screen recording, and system Recents preview snapshots across locked, dashboard, and viewer screens.
- 🧹 **Zero-Leak Auto-Lock & Buffer Zeroing**: Backgrounding the app (`onStop()`, except active SAF picker, MediaStore delete prompt, or explicit external-viewer handoffs) immediately locks the vault, clears entered PIN buffers, closes `EphemeralPdfSession` descriptors, zeroes decrypted in-memory `ByteArray` buffers (`bytes.fill(0)`), and purges `cacheDir/viewer_ephemeral` and `cacheDir/decrypted_temp`.
- 📦 **Private UID Sandbox & Backup Opt-Out**: Encrypted `.dat` payloads remain isolated inside `Context.getFilesDir()` (`vault_blobs/`), Room SQLite stores metadata only, and `android:allowBackup="false"` / `android:fullBackupContent="false"` block cloud or ADB extraction.

---

## 🧩 Format Compatibility Matrix

| Category | Formats / MIME Types | Rendering Strategy | Leak-Prevention Guarantee |
| :--- | :--- | :--- | :--- |
| 🖼️ **Images** | `image/*` (`.jpg`, `.jpeg`, `.png`, `.webp`, `.gif`, `.bmp`, `.heic`) | **Native In-App** (`BitmapFactory` → `ImageBitmap`, pinch-to-zoom & double-tap reset) | Decrypted strictly in RAM via `decryptDocumentBytes()`; byte arrays zeroed on close or lock. |
| 📄 **PDF Documents** | `application/pdf` (`.pdf`) | **Native In-App** (`PdfRenderer`, Page `X` of `Y` controls & pinch zoom) | Backed by private `cacheDir/viewer_ephemeral/` (`ParcelFileDescriptor`); excluded from `FileProvider` and wiped immediately on dispose or `onStop()`. |
| 📝 **Text & Code** | `text/*`, `application/json`, `application/xml`, `.txt`, `.md`, `.csv`, `.log` | **Native In-App** (Scrollable monospace `SelectionContainer`, line & size info) | Decoded in RAM (capped at `512 KB` / `200K` chars for large logs); transient bytes zeroed immediately after UTF-8 decode. |
| 🎵 **Audio & Video** | `audio/*`, `video/*` (`.mp3`, `.wav`, `.m4a`, `.aac`, `.ogg`, `.mp4`, `.mkv`, `.webm`) | **Native In-App** (`ByteArrayMediaDataSource` → `MediaPlayer` + `SurfaceView`, Play/Pause & seek) | Streamed directly from memory without writing media files to disk; player released and byte buffer zeroed on dispose. |
| 📦 **Archives, Office & Apps** | `.zip`, `.rar`, `.docx`, `.xlsx`, `.pptx`, `.apk`, unknown binaries | **External-Sandbox Fallback** (Encrypted metadata card + opt-in **Open with External App**) | Zero decryption on tap; decrypts only if explicitly exported to scoped `cacheDir/decrypted_temp/` (`FileProvider`), automatically purged on lock. |

---

## 🏗️ Architecture & Scoped Storage Lifecycle

<div align="center">

<img src="docs/images/architecture-diagram.png" alt="গোপনবক্স — GoponBox Architecture and Threat Model Diagram" width="100%" />

</div>

### How Scoped Storage & Memory-Only Playback Work Together

1. **Zero-Permission SAF Ingestion (`OpenDocument`)**: `VaultRepository.importDocument()` streams selected `content://` URIs off the main thread (`Dispatchers.IO`) into `CryptoEngine.encryptStream()`, writing `[IV || AES-256-GCM Ciphertext + Tag]` into `filesDir/vault_blobs/<uuid>.dat` and inserting metadata into Room (`VaultDatabase`).
2. **Verified Source Cleanup**: Only after confirming `.dat` size/integrity and Room insertion does GoponBox attempt removal via `DocumentsContract.deleteDocument()` or hand back an Android 11+ `MediaStore.createDeleteRequest` `IntentSender` prompt.
3. **Volatile RAM & Isolated Ephemeral Sandbox**:
   - **Images, Text & Audio/Video** call `VaultRepository.decryptDocumentBytes(documentId)` in RAM; `ByteArrayMediaDataSource` feeds `MediaPlayer` straight from memory without touching storage.
   - **PDFs** use `VaultRepository.openEphemeralPdf(documentId)` inside `cacheDir/viewer_ephemeral/`, which `res/xml/file_paths.xml` explicitly omits so external apps can never request or read PDF URIs.
   - **External-App Fallback & Restore Export**: `file_paths.xml` exposes **only** `cacheDir/decrypted_temp/` for opt-in unsupported-format handoffs; **Restore** calls `exportDecryptedToUri()` to stream straight into `ACTION_CREATE_DOCUMENT` and deletes the vault copy afterward.

---

## 🛠️ Tech Stack & Specifications

| Domain | Technology / Version |
| :--- | :--- |
| **Language** | Kotlin `2.0.21` (JVM 17) |
| **UI Framework** | Jetpack Compose (`androidx.compose:compose-bom:2024.10.01`, Material 3, Material Icons Extended) |
| **Architecture** | MVVM (`lifecycle-viewmodel-compose:2.8.7`, `StateFlow`) |
| **Cryptography** | Android Keystore (`AES/GCM/NoPadding`, 256-bit) + `PBKDF2WithHmacSHA256` (`120,000` iter) |
| **Authentication** | `androidx.biometric:biometric:1.1.0` + `PinSecurityManager` |
| **Database** | Room `2.8.0` via KSP `2.0.21-1.0.27` |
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

### 2. Run Unit & End-to-End Tests (`50` Automated Tests)

Run all JVM/Robolectric tests (`VaultDatabaseTest`, `CryptoEngineTest`, `PinSecurityManagerTest`, `VaultRepositoryTest`, `VaultViewModelTest`, `VaultEndToEndTest`):

```bash
# Standard Gradle unit & E2E test execution
./gradlew test

# Or run the full verification script (tests + debug APK + KSP & XML checks)
bash scripts/run_tests.sh
```

> On Windows PowerShell / CMD, replace `./gradlew` with `.\gradlew.bat` or execute `scripts/run_tests.sh` via Git Bash.
> Test XML reports are written to `app/build/test-results/testDebugUnitTest/`.

### 3. Build & Install the Debug APK

```bash
# Build debug APK cleanly
./gradlew assembleDebug

# Optional: build, install to a connected ADB device/emulator, and tail logcat
bash scripts/build_and_watch.sh --watch
```

**Compiled Output Artifacts:**

- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **HTML Test Report:** `app/build/reports/tests/testDebugUnitTest/index.html`

---

## 📚 Documentation & Project History

- [`PLAN.md`](PLAN.md) — Architectural blueprint & incremental engineering plan
- [`PROGRESS.md`](PROGRESS.md) — Milestone tracking & verification log
- [`docs/LAYER_0.md`](docs/LAYER_0.md) – [`docs/LAYER_6.md`](docs/LAYER_6.md) — Layer-by-layer build notes (`Layers 0–6`, post-release SAF/restore fixes, custom adaptive launcher branding, `PBKDF2` Vault PIN, and zero-leak in-app viewer all merged on `main`)
