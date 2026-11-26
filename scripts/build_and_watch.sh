#!/usr/bin/env bash
# ==============================================================================
# GoponBox (গোপনবক্স) — Layer 1 Build, Install & Logcat Watch Script
# Compatible with Linux/Ubuntu Bash and Windows Git Bash (MINGW64).
# Usage:
#   ./scripts/build_and_watch.sh           # Build debug APK & install if device attached
#   ./scripts/build_and_watch.sh --watch   # Also stream filtered logcat for com.cactus.goponbox
# ==============================================================================

set -euo pipefail

APP_ID="com.cactus.goponbox"
APK_PATH="app/build/outputs/apk/debug/app-debug.apk"
WATCH_LOGS=false

if [ "${1:-}" = "--watch" ] || [ "${1:-}" = "-w" ]; then
    WATCH_LOGS=true
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

echo "============================================================"
echo " গোপনবক্স (GoponBox) — Build & Deploy"
echo "============================================================"

case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
        GRADLE_CMD="./gradlew.bat"
        ;;
    *)
        GRADLE_CMD="./gradlew"
        ;;
esac

echo "[1/3] Compiling debug APK via $GRADLE_CMD assembleDebug..."
"$GRADLE_CMD" assembleDebug

if [ ! -f "$APK_PATH" ]; then
    echo "[ERROR] Expected APK not found at $APK_PATH" >&2
    exit 1
fi
echo "[PASS] Debug APK built: $APK_PATH"

echo ""
echo "[2/3] Checking ADB device connection..."
if ! command -v adb >/dev/null 2>&1; then
    echo "[WARN] 'adb' not found on PATH. Skipping install and logcat."
    exit 0
fi

CONNECTED_DEVICE="$(adb devices | awk 'NR>1 && $2=="device" {print $1; exit}')"
if [ -z "$CONNECTED_DEVICE" ]; then
    echo "[INFO] No connected Android device or emulator detected. Skipping install."
    exit 0
fi

echo "[PASS] Found device: $CONNECTED_DEVICE"
echo "[3/3] Installing $APK_PATH..."
adb -s "$CONNECTED_DEVICE" install -r "$APK_PATH"
adb -s "$CONNECTED_DEVICE" shell am start -n "$APP_ID/.MainActivity"

if [ "$WATCH_LOGS" = true ]; then
    echo ""
    echo "--- Streaming filtered logcat for $APP_ID (Ctrl+C to stop) ---"
    adb -s "$CONNECTED_DEVICE" logcat -c
    APP_PID="$(adb -s "$CONNECTED_DEVICE" shell pidof -s "$APP_ID" 2>/dev/null | tr -d '\r' || true)"
    if [ -n "$APP_PID" ]; then
        adb -s "$CONNECTED_DEVICE" logcat --pid="$APP_PID"
    else
        adb -s "$CONNECTED_DEVICE" logcat -s "AndroidRuntime:E" "GoponBox:*"
    fi
fi

