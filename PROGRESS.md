# গোপনবক্স (GoponBox) — Project Progress Tracker

> **Current Active Step:** Layer 6 Completed & Verified on `layer-6/e2e-hardening-release` (awaiting merge approval into `main`) — Release-ready across all layers (`30/30` tests + Debug/R8 Release builds passing).

---

## Layer Status Overview

| Layer | Title | Status | Documentation |
| :---: | :--- | :---: | :--- |
| **Layer 0** | Environment & Bash Setup | `[x] Completed & Merged` | [`docs/LAYER_0.md`](docs/LAYER_0.md) |
| **Layer 1** | Gradle & OS Security Skeleton | `[x] Completed & Merged` | [`docs/LAYER_1.md`](docs/LAYER_1.md) |
| **Layer 2** | Room Metadata DB | `[x] Completed & Merged` | [`docs/LAYER_2.md`](docs/LAYER_2.md) |
| **Layer 3** | Keystore & AES-256-GCM Engine | `[x] Completed & Merged` | [`docs/LAYER_3.md`](docs/LAYER_3.md) |
| **Layer 4** | SAF, Private Storage & Biometric Gate | `[x] Completed & Merged` | [`docs/LAYER_4.md`](docs/LAYER_4.md) |
| **Layer 5** | MVVM & Jetpack Compose UI | `[x] Completed & Merged` | [`docs/LAYER_5.md`](docs/LAYER_5.md) |
| **Layer 6** | End-to-End Hardening & Release Verification | `[x] Completed` *(on `layer-6/e2e-hardening-release`)* | [`docs/LAYER_6.md`](docs/LAYER_6.md) |

**Legend:** `[ ] Pending` | `[~] In Progress` | `[x] Completed`

> **Branching & Git Workflow:** One branch per layer (`layer-0/env-setup` through `layer-6/e2e-hardening-release`), keeping 2–3 realistic commits per layer branch. Merges into `main` and pushes require explicit approval.

---

## Chronological Activity Log

| Date | Milestone / Action | Details |
| :--- | :--- | :--- |
| **2026-11-26** | Repository & Documentation Foundation Initialized | Initialized local Git repository on `main`, configured `origin` remote, created `.gitignore`, authored `PLAN.md`, created `PROGRESS.md`, created `docs/LAYER_0.md`, and added `scripts/check_env.sh`. |
| **2026-11-26** | Layer 0 Completed (Windows Android Toolchain & Environment Setup) | Installed Microsoft OpenJDK 17 (`17.0.21.1+2-LTS`), downloaded Google Android Command-Line Tools (`15859902`), accepted SDK licenses, installed `platform-tools` (`37.0.3`), `platforms;android-35` (rev `2`), and `build-tools;35.0.0`, configured permanent User env vars (`JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `Path`), updated `scripts/check_env.sh` for `sdkmanager.bat` compatibility, and verified `6 passed, 0 missing` (`exit 0`). Merged to `main`. |
| **2026-11-26** | Layer 1 Completed & Merged to `main` | Configured Kotlin DSL Gradle `8.9`, AGP `8.7.2`, Kotlin `2.0.21`, KSP `2.0.21-1.0.27`, Room `2.8.0`, Biometric `1.1.0`, Coroutines `1.9.0`, and Compose Material 3; hardened `AndroidManifest.xml` (`allowBackup="false"`, scoped `FileProvider` for `decrypted_temp/`); enabled `FLAG_SECURE` + dark Compose skeleton in `MainActivity.kt`; added `scripts/build_and_watch.sh`; verified `assembleDebug` (`BUILD SUCCESSFUL`). Merged `layer-1/gradle-security-skeleton` into `main` (`66857ce`) and cleaned up merged branch. |
| **2026-11-26** | Added Root `README.md` | Authored [`README.md`](README.md) with project badges, OS security model, ASCII architecture data flow, security guarantees table, tech stack matrix, 6-layer roadmap, quick-start Bash commands, and project context. |
| **2026-11-26** | Layer 2 Completed & Verified on `layer-2/room-metadata-db` | Implemented `VaultFileEntity`, `VaultDao`, and double-checked locking `VaultDatabase` (`vault.db`); added Robolectric + in-memory Room `VaultDatabaseTest` (6/6 tests passing); created `scripts/run_tests.sh` verifying `testDebugUnitTest --info`, `assembleDebug`, and KSP-generated `VaultDatabase_Impl.kt`; documented schema and test results in `docs/LAYER_2.md`. Merged into `main` (`9793f69`). |
| **2026-11-26** | Layer 3 Completed & Verified on `layer-3/keystore-aes-gcm` | Implemented `KeystoreManager` (`AndroidKeyStore`, 256-bit AES-GCM with `setRandomizedEncryptionRequired(true)`) and `CryptoEngine` (8 KB chunked stream I/O with version/IV header framing and GCM tamper detection); added `CryptoEngineTest` (6/6 passing) and updated `scripts/run_tests.sh` (12/12 total unit tests + `assembleDebug` passing); documented in `docs/LAYER_3.md`. Merged into `main` (`e6ad843`). |
| **2026-11-26** | Layer 4 Completed & Verified on `layer-4/saf-storage-biometric` | Implemented `VaultRepository` (zero-permission SAF `ContentResolver` ingestion, `filesDir/vault_blobs` `.dat` storage, `cacheDir/decrypted_temp` `FileProvider` decryption, and cleanup helpers) and `BiometricAuthManager` (`BIOMETRIC_STRONG` / `DEVICE_CREDENTIAL` wrapper); added `VaultRepositoryTest` (6/6 passing) and updated `scripts/run_tests.sh` (18/18 total unit tests + `assembleDebug` passing); documented in `docs/LAYER_4.md`. Merged into `main` (`5a2b590`). |
| **2026-11-27** | Layer 5 Completed & Verified on `layer-5/mvvm-compose-ui` | Implemented `VaultUiState`, `VaultViewModel`, dark-themed Material 3 `VaultScreen` (biometric gate, search, document cards, delete dialog, SAF import FAB), and `MainActivity` (`FragmentActivity`, `FLAG_SECURE`, `ACTION_VIEW`, `onStop()` lock & cache wipe); added `VaultViewModelTest` (6/6 passing) and updated `scripts/run_tests.sh` (24/24 total unit tests + `assembleDebug` passing); documented in `docs/LAYER_5.md`. Merged into `main` (`72c17e8`). |
| **2026-11-27** | Layer 6 Completed & Verified on `layer-6/e2e-hardening-release` | Hardened duplicate-filename temp isolation (`cache/decrypted_temp/<id>/<name>`), `lockVault()` state reset, and R8 release minification/shrinking (`app/proguard-rules.pro` + `assembleRelease`); added `VaultEndToEndTest` (6/6 passing) and updated `scripts/run_tests.sh` (30/30 total unit tests + `assembleDebug` passing); documented release verification in `docs/LAYER_6.md`. |
