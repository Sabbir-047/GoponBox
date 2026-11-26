#!/usr/bin/env bash
# ==============================================================================
# GoponBox (গোপনবক্স) — Layer 2 Automated Test & Build Verification Runner
# Runs JVM Room unit tests, builds the debug APK, and verifies KSP codegen.
# ==============================================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
        GRADLE_CMD="./gradlew.bat"
        ;;
    *)
        GRADLE_CMD="./gradlew"
        ;;
esac

echo "============================================================"
echo " গোপনবক্স (GoponBox) — Test & Build Verification"
echo "============================================================"

echo "[1/3] Running JVM Unit Tests ($GRADLE_CMD testDebugUnitTest --info)..."
"$GRADLE_CMD" testDebugUnitTest --info

echo ""
echo "[2/3] Building Debug APK ($GRADLE_CMD assembleDebug)..."
"$GRADLE_CMD" assembleDebug

echo ""
echo "[3/3] Verifying KSP-generated VaultDatabase_Impl..."
GENERATED_IMPL="$(find app/build/generated/ksp -type f \( -name "VaultDatabase_Impl.kt" -o -name "VaultDatabase_Impl.java" \) 2>/dev/null | head -n 1 || true)"
if [ -z "$GENERATED_IMPL" ]; then
    echo "[ERROR] KSP-generated VaultDatabase_Impl was not found under app/build/generated/ksp" >&2
    exit 1
fi
echo "[PASS] Found KSP-generated implementation: $GENERATED_IMPL"
echo "[PASS] All unit tests and debug APK build succeeded."

