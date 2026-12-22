#!/usr/bin/env bash
set -euo pipefail

echo "[JARVIS-VILLAIN] Initializing Termux development environment..."

if command -v pkg >/dev/null 2>&1; then
  pkg update -y
  pkg install -y git python openssh curl wget jq nano tmux clang make zip unzip
else
  echo "[INFO] Not running inside Termux pkg environment; skipping pkg install."
fi

if [ ! -d ".venv" ]; then
  python3 -m venv .venv
fi

# shellcheck disable=SC1091
source .venv/bin/activate
pip install --upgrade pip
pip install -r backend/requirements.txt

if [ ! -f ".env" ] && [ -f ".env.example" ]; then
  cp .env.example .env
  echo "[INFO] Created .env from .env.example — update BACKEND_API_TOKEN before starting."
fi

echo "[OK] Termux environment ready. Run 'bash scripts/health_check.sh' or 'bash scripts/build_android.sh'."
