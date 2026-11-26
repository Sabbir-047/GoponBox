# গোপনবক্স (GoponBox) — Universal Master Plan

**Project:** গোপনবক্স (GoponBox) — Hardware-Backed Secure File Vault for Android  
**Package Name:** `com.cactus.goponbox`  
**Repository:** https://github.com/Sabbir-047/GoponBox.git  
**Team:** Team Cactus (Section 66-B, Department of CSE, Daffodil International University)  
**Course Context:** Operating Systems Lab Project

---

## 1. Project Overview & Core Security Mandate

**গোপনবক্স (GoponBox)** is a native Android application designed as a privacy-first, hardware-backed encrypted file vault. It demonstrates practical Operating Systems security, storage isolation, asynchronous I/O, and hardware-enforced authentication concepts on Android OS.

### Core Security Mandate

- **Authenticated Encryption at Rest:** All vaulted files are encrypted using **AES-256-GCM** (Galois/Counter Mode), guaranteeing both confidentiality and integrity/authenticity (tamper detection via GCM authentication tags).
- **Hardware-Backed Key Custody:** Master encryption keys are generated and stored inside the device's **Trusted Execution Environment (TEE)** / StrongBox via the **Android Keystore System**. Raw key material never enters application memory or plaintext disk storage.
- **Zero-Exposure Application Sandbox:** Encrypted payloads and metadata reside strictly inside the app's private Linux filesystem sandbox (`getFilesDir()` / internal Room database), inaccessible to other apps or unprivileged external storage scanners.
- **Biometric Hardware Gate:** Access to unlock the vault is gated by `AndroidX Biometric` bound to a hardware-backed `CryptoObject`, requiring cryptographic verification rather than a simple boolean UI bypass.
- **UI & Window Hardening:** Sensitive screens apply `WindowManager.LayoutParams.FLAG_SECURE` to prevent screenshots, screen recording, and recent-apps thumbnail leaks.

---

## 2. Tech Stack & Locked Build Specifications

To guarantee reproducible builds across Team Cactus workstations and VirtualBox/Linux evaluation environments, all core dependencies and SDK versions are locked:

| Component                       | Locked Specification                                                                  |
| :------------------------------ | :------------------------------------------------------------------------------------ |
| **Language**                    | Kotlin `2.0.21`                                                                       |
| **UI Toolkit**                  | Jetpack Compose (Material 3)                                                          |
| **Architecture**                | MVVM + Clean Layered Separation (UI -> ViewModel -> Repository/Engine -> OS/Hardware) |
| **Min SDK**                     | API `26` (Android 8.0 Oreo — required for modern Keystore & Biometric/SAF baselines)  |
| **Compile & Target SDK**        | API `35` (Android 15)                                                                 |
| **Gradle Wrapper**              | `8.9`                                                                                 |
| **Android Gradle Plugin (AGP)** | `8.7.2`                                                                               |
| **Local Metadata Database**     | Room DB `2.8.0`                                                                       |
| **Authentication**              | AndroidX Biometric (`CryptoObject`-bound)                                             |
| **Cryptography**                | Android Keystore (TEE) + `javax.crypto.Cipher` (`AES/GCM/NoPadding`)                  |
| **External File Ingestion**     | Storage Access Framework (SAF — `OpenDocument` / `ContentResolver`)                   |
| **Concurrency**                 | Kotlin Coroutines (`Dispatchers.IO` / `Dispatchers.Default` / `Dispatchers.Main`)     |

---

## 3. Operating Systems Concepts Applied

GoponBox maps classical Operating Systems theory directly onto Android's Linux kernel and middleware architecture:

1. **App-Private Sandboxing & Discretionary Access Control (`getFilesDir()`):**
   - Android assigns each installed application a unique Linux UID/GID and an isolated directory under `/data/data/com.cactus.goponbox/files/`.
   - Encrypted blobs are stored strictly inside `getFilesDir()`, leveraging kernel-level filesystem permissions (`rwx------`) and SELinux domains so no third-party app can read or tamper with vault files.
2. **Hardware Isolation via Trusted Execution Environment (TEE):**
   - Keys created in the Android Keystore (`AndroidKeyStore`) are generated inside a separate secure processor/TEE isolated from the main Android OS kernel.
   - Even if app memory is inspected, the AES-256 key bytes cannot be extracted; encryption/decryption operations are delegated to the TEE boundary.
3. **Chunked Stream I/O & Coroutines (OOM & ANR Prevention):**
   - Loading large media or documents into a single `ByteArray` risks `OutOfMemoryError` (OOM) due to per-process heap limits, while blocking the main UI thread triggers an **Application Not Responding (ANR)** watchdog kill.
   - GoponBox processes file streams in fixed-size buffers on `Dispatchers.IO` using `CipherInputStream` / `CipherOutputStream` (or chunked stream pipelines), keeping memory usage constant ($O(1)$ buffer footprint) and the UI thread responsive.
4. **Hardware-Bound `CryptoObject` Authentication:**
   - Rather than trusting an in-memory `isAuthenticated = true` flag, `BiometricPrompt` unlocks a `BiometricPrompt.CryptoObject` wrapping the initialized `Cipher`. The Keystore only authorizes key usage after the TEE verifies the biometric sensor hardware signal.
5. **Window Buffer & Surface Protection (`FLAG_SECURE`):**
   - Setting `FLAG_SECURE` on the `Activity` window instructs Android's `SurfaceFlinger` compositor to treat the app's window buffer as secure, blocking screenshots, screen-casting, and system task-switcher snapshots.

---

## 4. The 6-Layer Incremental Roadmap

Development proceeds strictly layer by layer. Each layer must be verified and documented before advancing to the next.

### Layer 0: Environment & Bash Setup

- Audit and verify JDK 17, Android SDK 35 (`platforms;android-35`, `build-tools;35.0.0`), `platform-tools` (`adb`), `git`, and Bash tooling.
- Establish environment verification scripts (`scripts/check_env.sh`) compatible with both VirtualBox Ubuntu and Windows Git Bash.
- **Deliverable:** Verified host/VM build environment and passing `scripts/check_env.sh`.

### Layer 1: Gradle & OS Security Skeleton

- Scaffold the Android project structure for `com.cactus.goponbox` with locked Gradle `8.9`, AGP `8.7.2`, Kotlin `2.0.21`, Min SDK `26`, Target/Compile SDK `35`, and Jetpack Compose dependencies.
- Configure `AndroidManifest.xml` (no broad storage permissions; `allowBackup="false"` to prevent unencrypted cloud/ADB backup leaks) and `MainActivity` with `FLAG_SECURE` window protection.
- **Deliverable:** Clean Gradle sync, `./gradlew assembleDebug` success, and verified `FLAG_SECURE` shell.

### Layer 2: Room Metadata DB

- Implement Room `2.8.0` entities, DAOs, and database singleton storing encrypted vault item metadata (UUID filename reference, original display name, MIME type, size, timestamps, IV/metadata).
- Keep plaintext file contents out of SQLite; Room indexes only vault metadata.
- **Deliverable:** Verified Room schema, CRUD DAO unit/instrumented tests.

### Layer 3: Keystore & AES-256-GCM Engine

- Build the Android Keystore key manager (`KeyGenParameterSpec` with `PURPOSE_ENCRYPT | PURPOSE_DECRYPT`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, 256-bit key size, and biometric/user-auth binding).
- Implement the chunked streaming AES-256-GCM encryption/decryption engine running on `Dispatchers.IO` with per-file unique IVs and GCM integrity verification.
- **Deliverable:** End-to-end cryptographic unit/instrumented tests verifying round-trip encryption, IV uniqueness, and tamper detection.

### Layer 4: SAF, Private Storage & Biometric Gate

- Integrate Storage Access Framework (`ActivityResultContracts.OpenDocument`) to safely import user-selected files via `ContentResolver` without requesting `READ_EXTERNAL_STORAGE` / `MANAGE_EXTERNAL_STORAGE`.
- Implement private vault storage management under `getFilesDir()`, optional secure source-file cleanup prompts, and `BiometricPrompt` + `CryptoObject` gate.
- **Deliverable:** Functional OS integration layer (SAF import -> AES-GCM encrypt -> `getFilesDir()` write -> Biometric decrypt).

### Layer 5: MVVM & Jetpack Compose UI

- Build clean `ViewModel` state management (`StateFlow`) and Material 3 Jetpack Compose screens: Biometric Lock Screen, Vault Dashboard, File Import/Preview flows, and Security Status indicators.
- Ensure seamless handling of lifecycle backgrounding (auto-lock on background/screen-off) and error states.
- **Deliverable:** Complete, evaluator-ready GoponBox application verified on emulator/device.

---

## 5. Bash Automation Strategy (`scripts/`)

To support reproducible workflows in both **VirtualBox Ubuntu** (primary OS Lab environment) and **Windows Git Bash**, all automation scripts live in `scripts/` and follow strict conventions:

- **POSIX/Bash Compatibility:** Written in clean `#!/usr/bin/env bash` with LF (`\n`) line endings and executable permissions (`chmod +x`).
- **Zero Side Effects on Audit:** Diagnostic scripts (starting with `scripts/check_env.sh`) read environment state and report clear `[PASS]` / `[MISSING]` statuses without silently mutating system configuration.
- **Planned Scripts:**
  - `scripts/check_env.sh` — Audits `java`, `adb`, `sdkmanager`, `git`, `JAVA_HOME`, and `ANDROID_HOME`.
  - Future layer scripts (as needed in Layers 1–5) for automated Gradle verification, APK inspection, and ADB logcat/sandbox checks.

---

## 6. Documentation & Git Hygiene Rules

1. **Step-Wise Layer Logs (`docs/LAYER_X.md`):**
   - Every layer (Layers 0 through 5) has a dedicated checklist and verification log in `docs/LAYER_0.md` … `docs/LAYER_5.md`.
   - No layer is marked complete until all checklist items and verification commands are recorded.
2. **Living Progress Tracker (`PROGRESS.md`):**
   - `PROGRESS.md` in the repository root serves as the single source of truth for current layer status, active task banner, and chronological activity history.
3. **Per-Layer Branching & Manual Git Control:**
   - **Per-Layer Branches:** Each layer is developed on its own dedicated branch:
     - `layer-0/env-setup`
     - `layer-1/gradle-security-skeleton`
     - `layer-2/room-metadata-db`
     - `layer-3/keystore-aes-gcm`
     - `layer-4/saf-storage-biometric`
     - `layer-5/mvvm-compose-ui`
   - **Lean Commit Cadence:** Keep commits minimal and realistic (around 2–3 meaningful commits per layer branch; never excessive micro-commits).
   - **Manual Approval Gate:** **Never** commit, merge into `main`, or push without explicit user/team approval.
   - Review `git status` and `git diff` before staging or committing any milestone.
   - Keep `.gitignore` strict so generated Gradle caches, `build/` directories, `local.properties`, IDE metadata, and `.apk` binaries are never committed.
