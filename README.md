<div align="center">

# 🔐 গোপনবক্স (GoponBox)

**Hardware-Backed Zero-Trust Document Vault for Android OS**

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Android SDK](https://img.shields.io/badge/Android_SDK-26%E2%80%9335-3DDC84?style=for-the-badge&logo=android&logoColor=black)](https://developer.android.com/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Encryption](https://img.shields.io/badge/Crypto-AES--256--GCM-0F766E?style=for-the-badge&logo=letsencrypt&logoColor=white)](https://developer.android.com/privacy-and-security/cryptography)
[![Keystore](https://img.shields.io/badge/Android_Keystore-TEE_Backed-B91C1C?style=for-the-badge&logo=arm&logoColor=white)](https://developer.android.com/privacy-and-security/keystore)
[![OS Lab](https://img.shields.io/badge/OS_Lab-CSE_324_%7C_Team_Cactus-1F2937?style=for-the-badge)](#7-contributors--academic-context)

</div>

---

## 1. Why গোপনবক্স? (Core Problem & OS Security Model)

Most consumer "file locker" apps merely hide files behind a PIN screen or rename extensions on shared external storage (`/sdcard/`), leaving plaintext documents readable via USB, ADB, or any app with storage access.

**গোপনবক্স (GoponBox)** enforces **defense-in-depth at the Android Operating System layer**:

- **No Shared Storage Footprint:** Imports documents via Storage Access Framework (SAF) streams without ever requesting broad `READ_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE` permissions.
- **Hardware-Isolated Key Custody:** Cryptographic keys are generated inside the device's **Trusted Execution Environment (TEE)** via Android Keystore — raw key material never enters application heap memory.
- **Linux Sandbox Isolation:** Ciphertext blobs stay strictly inside `Context.getFilesDir()` (UID-isolated `/data/data/com.cactus.goponbox/files/`), while Room SQLite indexes only metadata.
- **Constant-Memory Stream I/O:** Chunked `CipherInputStream` / `CipherOutputStream` pipelines on `Dispatchers.IO` prevent `OutOfMemoryError` (OOM) and main-thread ANRs on large files.

---

## 2. System Architecture & Data Flow

```text
+-----------------------------------------------------------------------------+
|                        গোপনবক্স (GoponBox) Data Flow                         |
+-----------------------------------------------------------------------------+

  [ External Document ]
           |
           |  1. SAF OpenDocument (Content URI, zero storage permissions)
           v
  +-------------------------------------------------------------------+
  |  Chunked Stream Encryption Engine (Dispatchers.IO)                |
  |  * Cipher: AES/GCM/NoPadding (256-bit key + per-file random IV)   |
  |  * Key Custody: Android Keystore (Hardware TEE)                   |
  +-------------------------------------------------------------------+
           |                                      |
           | 2a. Ciphertext Blob                  | 2b. Metadata Only
           v                                      v
  +-------------------------------+    +------------------------------+
  |  App-Private Sandbox          |    |  Room SQLite Database        |
  |  getFilesDir() (rwx------)    |    |  UUID, displayName, MIME,    |
  |  Zero plaintext at rest       |    |  size, IV, timestamps        |
  +-------------------------------+    +------------------------------+
           |
           |  3. Unlock Request -> BiometricPrompt (Hardware CryptoObject)
           v
  +-------------------------------------------------------------------+
  |  Ephemeral Preview & Cleanup                                      |
  |  * Scoped FileProvider -> cache/decrypted_temp/ ONLY              |
  |  * Auto-wipe temp previews & re-lock on background / screen-off   |
  +-------------------------------------------------------------------+
```

---

## 3. OS Security Guarantees

| Threat Vector | OS Defense Mechanism | Implementation | Status |
| :--- | :--- | :--- | :---: |
| **Screenshots, Screen Casting & Recents Previews** | `SurfaceFlinger` secure window buffer | `WindowManager.LayoutParams.FLAG_SECURE` in `MainActivity.onCreate()` | `[x] Active` |
| **Unencrypted Cloud / ADB Backups** | OS Backup Agent opt-out | `android:allowBackup="false"` & `android:fullBackupContent="false"` | `[x] Active` |
| **Key Extraction from App Memory** | Hardware Trusted Execution Environment | Android Keystore (`AndroidKeyStore`) with `AES-256-GCM` & `CryptoObject` | `[ ] Layer 3–4` |
| **Unauthorized URI / Sandbox Leakage** | Scoped `FileProvider` path restriction | `file_paths.xml` exposes **only** `<cache-path name="decrypted_temp" path="decrypted_temp/" />` | `[x] Active` |
| **Broad Shared-Storage Exposure** | Zero-Permission SAF Stream Ingestion | `ActivityResultContracts.OpenDocument` + `ContentResolver` on `Dispatchers.IO` | `[ ] Layer 4` |

---

## 4. Tech Stack & Build Matrix

| Domain | Technology / Specification |
| :--- | :--- |
| **Language** | Kotlin `2.0.21` |
| **UI Framework** | Jetpack Compose (`compose-bom:2024.10.01`, Material 3, Material Icons Extended) |
| **Architecture** | MVVM (`lifecycle-viewmodel-compose:2.8.7`, `StateFlow`) |
| **Cryptography** | Android Keystore (TEE) + `AES/GCM/NoPadding` (256-bit, per-file IV) |
| **Authentication** | `androidx.biometric:biometric:1.1.0` (`CryptoObject`-bound) |
| **Persistence** | Room `2.8.0` (KSP `2.0.21-1.0.27`) for metadata + `getFilesDir()` for encrypted blobs |
| **Concurrency** | `kotlinx-coroutines-android:1.9.0` (`Dispatchers.IO` / `Default` / `Main`) |
| **Build & SDK** | Gradle `8.9`, AGP `8.7.2`, `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35` |

---

## 5. 6-Layer Incremental Roadmap

| Layer | Milestone | Status | Documentation |
| :---: | :--- | :---: | :--- |
| **Layer 0** | Environment & Bash Setup | `[x] Completed & Merged` | [`docs/LAYER_0.md`](docs/LAYER_0.md) |
| **Layer 1** | Gradle & OS Security Skeleton | `[x] Completed & Merged` | [`docs/LAYER_1.md`](docs/LAYER_1.md) |
| **Layer 2** | Room Metadata DB | `[ ] Upcoming` | `docs/LAYER_2.md` *(planned)* |
| **Layer 3** | Keystore & AES-256-GCM Engine | `[ ] Upcoming` | `docs/LAYER_3.md` *(planned)* |
| **Layer 4** | SAF, Private Storage & Biometric Gate | `[ ] Upcoming` | `docs/LAYER_4.md` *(planned)* |
| **Layer 5** | MVVM & Jetpack Compose UI | `[ ] Upcoming` | `docs/LAYER_5.md` *(planned)* |

> **Planning & Tracking:** See [`PLAN.md`](PLAN.md) for the master architectural specification and [`PROGRESS.md`](PROGRESS.md) for the live milestone log.

---

## 6. Quick Start & Bash Automation (`scripts/`)

All helper scripts support both **Ubuntu (VirtualBox)** and **Windows Git Bash**:

```bash
# 1. Verify JDK 17, Android SDK 35, ADB, Git, and environment variables
bash scripts/check_env.sh

# 2. Compile debug APK, install via ADB (if connected), and stream filtered logcat
bash scripts/build_and_watch.sh --watch
```

---

## 7. Contributors & Academic Context

Built by **Team Cactus** for the **Operating Systems Lab (`CSE 324`, Section 66-B)**, Department of Computer Science & Engineering, **Daffodil International University (DIU)**.

| Contributor | Role / Focus | GitHub |
| :--- | :--- | :--- |
| **Sabbir Bhuiyan** | Architecture, Keystore Crypto & OS Security | [@Sabbir-047](https://github.com/Sabbir-047) |
| **Al Sams Huzaifa** | Storage Layer, Biometric Flow & Compose UI | — |
