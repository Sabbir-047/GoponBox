# গোপনবক্স (GoponBox) — Project Progress Tracker

> **Current Active Step:** Layer 1 Merged into `main` & `README.md` Published — Ready to begin **Layer 2: Room Metadata DB** (`layer-2/room-metadata-db`) upon confirmation.

---

## Layer Status Overview

| Layer | Title | Status | Documentation |
| :---: | :--- | :---: | :--- |
| **Layer 0** | Environment & Bash Setup | `[x] Completed & Merged` | [`docs/LAYER_0.md`](docs/LAYER_0.md) |
| **Layer 1** | Gradle & OS Security Skeleton | `[x] Completed & Merged` | [`docs/LAYER_1.md`](docs/LAYER_1.md) |
| **Layer 2** | Room Metadata DB | `[ ] Pending` | `docs/LAYER_2.md` *(planned)* |
| **Layer 3** | Keystore & AES-256-GCM Engine | `[ ] Pending` | `docs/LAYER_3.md` *(planned)* |
| **Layer 4** | SAF, Private Storage & Biometric Gate | `[ ] Pending` | `docs/LAYER_4.md` *(planned)* |
| **Layer 5** | MVVM & Jetpack Compose UI | `[ ] Pending` | `docs/LAYER_5.md` *(planned)* |

**Legend:** `[ ] Pending` | `[~] In Progress` | `[x] Completed`

> **Branching & Git Workflow:** One branch per layer (`layer-0/env-setup` through `layer-5/mvvm-compose-ui`), keeping 2–3 realistic commits per layer branch. Merges into `main` and pushes require explicit approval.

---

## Chronological Activity Log

| Date | Milestone / Action | Details |
| :--- | :--- | :--- |
| **2026-11-26** | Repository & Documentation Foundation Initialized | Initialized local Git repository on `main`, configured `origin` (`https://github.com/Sabbir-047/GoponBox.git`), created `.gitignore`, authored `PLAN.md`, created `PROGRESS.md`, created `docs/LAYER_0.md`, and added `scripts/check_env.sh`. |
| **2026-11-26** | Layer 0 Completed (Windows Android Toolchain & Environment Setup) | Installed Microsoft OpenJDK 17 (`17.0.21.1+2-LTS`), downloaded Google Android Command-Line Tools (`15859902`), accepted SDK licenses, installed `platform-tools` (`37.0.3`), `platforms;android-35` (rev `2`), and `build-tools;35.0.0`, configured permanent User env vars (`JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `Path`), updated `scripts/check_env.sh` for `sdkmanager.bat` compatibility, and verified `6 passed, 0 missing` (`exit 0`). Merged to `main`. |
| **2026-11-26** | Layer 1 Completed & Merged to `main` | Configured Kotlin DSL Gradle `8.9`, AGP `8.7.2`, Kotlin `2.0.21`, KSP `2.0.21-1.0.27`, Room `2.8.0`, Biometric `1.1.0`, Coroutines `1.9.0`, and Compose Material 3; hardened `AndroidManifest.xml` (`allowBackup="false"`, scoped `FileProvider` for `decrypted_temp/`); enabled `FLAG_SECURE` + dark Compose skeleton in `MainActivity.kt`; added `scripts/build_and_watch.sh`; verified `assembleDebug` (`BUILD SUCCESSFUL`). Merged `layer-1/gradle-security-skeleton` into `main` (`66857ce`) and cleaned up merged branch. |
| **2026-11-26** | Added Root `README.md` | Authored [`README.md`](README.md) with project badges, OS security model, ASCII architecture data flow, security guarantees table, tech stack matrix, 6-layer roadmap, quick-start Bash commands, and Team Cactus attribution. |
