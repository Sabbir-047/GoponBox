# Layer 1: Gradle & OS Security Skeleton

**Branch:** `layer-1/gradle-security-skeleton`  
**Status:** `[x] Completed` (Verified on `2026-11-26`; awaiting merge approval to `main`)  
**Goal:** Establish the Kotlin DSL Gradle build configuration (`com.cactus.goponbox`) and OS-level security hardening baseline (`FLAG_SECURE`, backup disabling, scoped `FileProvider`, and build automation).

---

## Layer 1 Checklist

### 1. Gradle Kotlin DSL & Locked Toolchain
- [x] `settings.gradle.kts`, root `build.gradle.kts`, `gradle.properties`, and `app/build.gradle.kts` configured with:
  - **Gradle Wrapper:** `8.9` (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`)
  - **AGP:** `8.7.2`
  - **Kotlin:** `2.0.21` + Compose Compiler Plugin (`org.jetbrains.kotlin.plugin.compose`)
  - **KSP:** `2.0.21-1.0.27`
  - **SDK Targets:** `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`
- [x] Locked dependencies configured:
  - Room `2.8.0` (`room-runtime`, `room-ktx`, KSP `room-compiler`)
  - AndroidX Biometric `1.1.0`
  - Kotlinx Coroutines Android `1.9.0`
  - Lifecycle ViewModel Compose `2.8.7` & Lifecycle Runtime KTX `2.8.7`
  - Jetpack Compose BOM (`2024.10.01`), Material 3, and Material Icons Extended
- [x] `local.properties` created locally pointing to `C:\\Users\\Maverick\\AppData\\Local\\Android\\Sdk` and kept ignored by `.gitignore`.

### 2. OS Security Hardening
- [x] `app/src/main/AndroidManifest.xml`:
  - `android:allowBackup="false"` and `android:fullBackupContent="false"` set to block unencrypted ADB/cloud backups of vault metadata and files.
  - Zero broad storage permissions (`READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE` omitted).
  - Scoped `FileProvider` registered (`authorities="${applicationId}.fileprovider"`, `exported="false"`, `grantUriPermissions="true"`).
- [x] `app/src/main/res/xml/file_paths.xml`:
  - Exposes ONLY `<cache-path name="decrypted_temp" path="decrypted_temp/" />`, keeping `getFilesDir()` private vault blobs unexposed.
- [x] `app/src/main/java/com/cactus/goponbox/MainActivity.kt`:
  - Applies `window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)` in `onCreate()` to protect the SurfaceFlinger window buffer against screenshots, screen casting, and recents thumbnails.
  - Renders a dark-themed Jetpack Compose skeleton UI displaying `"গোপনবক্স"` and `"Layer 1: OS Security Skeleton Ready"`.

### 3. Bash Build Automation & Verification
- [x] Created `scripts/build_and_watch.sh` (LF line endings) to compile the debug APK, install via `adb` when a device/emulator is connected, and optionally stream filtered `logcat` (`--watch`).
- [x] Verified `.\gradlew.bat assembleDebug --no-daemon` succeeded with zero errors.

---

## Verification Output (`2026-11-26`)

```text
> .\gradlew.bat assembleDebug --no-daemon
...
> Task :app:kspDebugKotlin
> Task :app:compileDebugKotlin
> Task :app:dexBuilderDebug
> Task :app:packageDebug
> Task :app:assembleDebug

BUILD SUCCESSFUL in 6m 49s
36 actionable tasks: 36 executed
```

