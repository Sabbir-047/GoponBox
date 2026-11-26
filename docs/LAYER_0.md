# Layer 0: Environment & Bash Setup

**Goal:** Verify that the host workstation (Windows Git Bash or VirtualBox Ubuntu) has all required Java, Android SDK, ADB, Git, and Bash tooling configured cleanly before scaffolding the Gradle/Kotlin codebase in Layer 1.

**Status:** `[x] Completed` (Windows Toolchain Verified on `2026-11-26`)

---

## Layer 0 Checklist

### 1. Java Development Kit (JDK 17)
- [x] `java` is available on `PATH` and reports **JDK 17** (`openjdk version "17.0.21.1" 2026-11-17 LTS`, Microsoft Build of OpenJDK `17.0.21.102`).
- [x] `JAVA_HOME` environment variable is set permanently (User level) to `C:\Program Files\Microsoft\jdk-17.0.21.102-hotspot`, and `%JAVA_HOME%\bin` is on User `Path`.

### 2. Android SDK (API 35) & Command-Line Tools
- [x] `ANDROID_HOME` and `ANDROID_SDK_ROOT` environment variables are set permanently (User level) to `C:\Users\Maverick\AppData\Local\Android\Sdk`.
- [x] Android Command-Line Tools (`commandlinetools-win-15859902_latest.zip`) extracted to `C:\Users\Maverick\AppData\Local\Android\Sdk\cmdline-tools\latest`, with `%ANDROID_HOME%\cmdline-tools\latest\bin` on User `Path`.
- [x] SDK licenses accepted (`sdkmanager.bat --licenses`).
- [x] Android SDK Platform `platforms;android-35` (rev `2`) is installed.
- [x] Android SDK Build-Tools `build-tools;35.0.0` (`35.0.0`) is installed.

### 3. Android Debug Bridge (ADB) & Device/Emulator Readiness
- [x] `adb` is available on `PATH` (`%ANDROID_HOME%\platform-tools`, package `platform-tools` `37.0.3`).
- [x] `adb version` executes cleanly (`Android Debug Bridge version 1.0.41`, `Version 37.0.3-16887417`).
- [ ] Target Android emulator (API 26–35) or physical test device attached via `adb devices` *(no device/emulator attached yet; to be connected/created when running on-device verification in Layer 1+)*.

### 4. Git & Bash Tooling
- [x] `git` is installed and accessible from Bash (`/mingw64/bin/git`).
- [x] `scripts/check_env.sh` has LF (`\n`) line endings and supports both `sdkmanager` (Linux/Ubuntu) and `sdkmanager.bat` (Windows Git Bash).
- [x] Running `bash scripts/check_env.sh` exits with `0` (`6 passed, 0 missing`).

---

## Verification Command

Run the environment audit script from the repository root in Windows Git Bash or Ubuntu Bash:

```bash
bash scripts/check_env.sh
```

---

## Audit Notes (`2026-11-26` — Windows 11 / Git Bash `MINGW64_NT-10.0-26300`)

### Environment Variables (User Scope)
- `JAVA_HOME`: `C:\Program Files\Microsoft\jdk-17.0.21.102-hotspot`
- `ANDROID_HOME`: `C:\Users\Maverick\AppData\Local\Android\Sdk`
- `ANDROID_SDK_ROOT`: `C:\Users\Maverick\AppData\Local\Android\Sdk`
- User `Path` additions: `%JAVA_HOME%\bin`, `%ANDROID_HOME%\cmdline-tools\latest\bin`, `%ANDROID_HOME%\platform-tools`

### Verification Output
```text
$ bash scripts/check_env.sh
============================================================
 গোপনবক্স (GoponBox) — Layer 0 Environment Check
 Host OS: MINGW64_NT-10.0-26300 (x86_64)
============================================================

--- Required CLI Tools ---
[PASS]    Git (/mingw64/bin/git)
[PASS]    Java Runtime / JDK (/c/Program Files/Microsoft/jdk-17.0.21.102-hotspot/bin/java)
          Version: openjdk version "17.0.21.1" 2026-11-17 LTS
[PASS]    Android Debug Bridge (adb) (/c/Users/Maverick/AppData/Local/Android/Sdk/platform-tools/adb)
[PASS]    Android SDK Manager (sdkmanager) (/c/Users/Maverick/AppData/Local/Android/Sdk/cmdline-tools/latest/bin/sdkmanager.bat)

--- Required Environment Variables ---
[PASS]    JAVA_HOME is set (C:\Program Files\Microsoft\jdk-17.0.21.102-hotspot)
[PASS]    ANDROID_HOME is set (C:\Users\Maverick\AppData\Local\Android\Sdk)

============================================================
 Summary: 6 passed, 0 missing
============================================================
```

```text
> sdkmanager.bat --list_installed
Installed packages:
  Path                 | Version | Description                | Location
  -------              | ------- | -------                    | -------
  build-tools;35.0.0   | 35.0.0  | Android SDK Build-Tools 35 | build-tools\35.0.0
  platform-tools       | 37.0.3  | Android SDK Platform-Tools | platform-tools
  platforms;android-35 | 2       | Android SDK Platform 35    | platforms\android-35
```
