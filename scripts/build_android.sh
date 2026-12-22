#!/usr/bin/env bash
set -euo pipefail

echo "[JARVIS-VILLAIN] Checking Android build environment..."

if ! command -v java >/dev/null 2>&1; then
  echo "[ERROR] Java JDK not detected."
  echo "Strategy A: Use Termux for Git/Python/backend and build APK on workstation or GitHub Actions CI."
  exit 1
fi

if [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -z "${ANDROID_HOME:-}" ]; then
  echo "[ERROR] ANDROID_SDK_ROOT / ANDROID_HOME is not configured in this environment."
  echo "Strategy A: Push your branch and let .github/workflows/ci.yml compile the APK."
  echo "Strategy B: Install a compatible Android SDK/build-tools toolchain before running local Gradle."
  exit 1
fi

./gradlew assembleDebug
echo "[OK] APK compiled cleanly."
