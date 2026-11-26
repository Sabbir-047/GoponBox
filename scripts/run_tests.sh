#!/usr/bin/env bash
# ==============================================================================
# GoponBox (গোপনবক্স) — Automated Test & Build Verification Runner
# Runs JVM unit tests (Room + CryptoEngine), builds debug APK, and verifies outputs.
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

echo "[1/4] Running JVM Unit Tests ($GRADLE_CMD testDebugUnitTest --info)..."
"$GRADLE_CMD" testDebugUnitTest --info

echo ""
echo "[2/4] Building Debug APK ($GRADLE_CMD assembleDebug)..."
"$GRADLE_CMD" assembleDebug

echo ""
echo "[3/4] Verifying KSP-generated VaultDatabase_Impl..."
GENERATED_IMPL="$(find app/build/generated/ksp -type f \( -name "VaultDatabase_Impl.kt" -o -name "VaultDatabase_Impl.java" \) 2>/dev/null | head -n 1 || true)"
if [ -z "$GENERATED_IMPL" ]; then
    echo "[ERROR] KSP-generated VaultDatabase_Impl was not found under app/build/generated/ksp" >&2
    exit 1
fi
echo "[PASS] Found KSP-generated implementation: $GENERATED_IMPL"

echo ""
echo "[4/4] Verifying XML test reports (VaultDatabaseTest, CryptoEngineTest, VaultRepositoryTest, VaultViewModelTest & VaultEndToEndTest)..."
for suite in \
    "com.cactus.goponbox.data.db.VaultDatabaseTest" \
    "com.cactus.goponbox.security.CryptoEngineTest" \
    "com.cactus.goponbox.data.repository.VaultRepositoryTest" \
    "com.cactus.goponbox.ui.VaultViewModelTest" \
    "com.cactus.goponbox.e2e.VaultEndToEndTest"; do
    REPORT="app/build/test-results/testDebugUnitTest/TEST-${suite}.xml"
    if [ ! -f "$REPORT" ]; then
        echo "[ERROR] Missing test report: $REPORT" >&2
        exit 1
    fi
    if ! grep -q 'failures="0"' "$REPORT" || ! grep -q 'errors="0"' "$REPORT" || ! grep -q 'skipped="0"' "$REPORT"; then
        echo "[ERROR] Test suite reported failures, errors, or skipped tests: $REPORT" >&2
        cat "$REPORT" >&2
        exit 1
    fi
    echo "[PASS] Verified zero failures/errors in $REPORT"
done

echo ""
echo "[PASS] All unit tests, XML checks, KSP checks, and debug APK build succeeded."
