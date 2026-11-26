#!/usr/bin/env bash
# ==============================================================================
# GoponBox (গোপনবক্স) — Layer 0 Environment Audit Script
# Compatible with VirtualBox Ubuntu (Linux) and Windows Git Bash (MSYS2/MinGW).
# ==============================================================================

set -u

PASS_COUNT=0
MISSING_COUNT=0

pass() {
    printf "[PASS]    %s\n" "$1"
    PASS_COUNT=$((PASS_COUNT + 1))
}

missing() {
    printf "[MISSING] %s\n" "$1"
    MISSING_COUNT=$((MISSING_COUNT + 1))
}

check_cmd() {
    local label="$1"
    shift
    local cmd
    for cmd in "$@"; do
        if command -v "$cmd" >/dev/null 2>&1; then
            local loc
            loc="$(command -v "$cmd")"
            pass "$label ($loc)"
            return 0
        fi
    done
    missing "$label ('$1' not found on PATH)"
    return 1
}

check_env_var() {
    local var_name="$1"
    local val="${!var_name:-}"
    if [ -n "$val" ]; then
        if [ -d "$val" ]; then
            pass "$var_name is set ($val)"
        else
            missing "$var_name is set ($val) but directory does not exist"
        fi
    else
        missing "$var_name is not set"
    fi
}

echo "============================================================"
echo " গোপনবক্স (GoponBox) — Layer 0 Environment Check"
echo " Host OS: $(uname -s) ($(uname -m))"
echo "============================================================"
echo ""

echo "--- Required CLI Tools ---"
check_cmd "Git" "git"
check_cmd "Java Runtime / JDK" "java"
if command -v java >/dev/null 2>&1; then
    JAVA_VER="$(java -version 2>&1 | head -n 1)"
    printf "          Version: %s\n" "$JAVA_VER"
fi
check_cmd "Android Debug Bridge (adb)" "adb"
check_cmd "Android SDK Manager (sdkmanager)" "sdkmanager" "sdkmanager.bat"

echo ""
echo "--- Required Environment Variables ---"
check_env_var "JAVA_HOME"
check_env_var "ANDROID_HOME"

echo ""
echo "============================================================"
printf " Summary: %d passed, %d missing\n" "$PASS_COUNT" "$MISSING_COUNT"
echo "============================================================"

if [ "$MISSING_COUNT" -gt 0 ]; then
    exit 1
fi

exit 0

