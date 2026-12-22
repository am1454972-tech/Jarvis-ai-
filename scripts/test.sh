#!/usr/bin/env bash
set -euo pipefail

echo "[JARVIS-VILLAIN] Running backend unit checks..."
if [ -d "backend/tests" ] && command -v pytest >/dev/null 2>&1; then
  pytest backend/tests
else
  echo "[INFO] pytest not installed; run 'bash scripts/termux_setup.sh' first."
fi
