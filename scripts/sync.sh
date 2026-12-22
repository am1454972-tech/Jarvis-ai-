#!/usr/bin/env bash
set -euo pipefail

BRANCH="${1:-$(git rev-parse --abbrev-ref HEAD)}"
echo "[JARVIS-VILLAIN] Syncing branch '${BRANCH}'..."
git fetch origin
git status --short
echo "[OK] Fetch complete. Review changes before pulling or pushing."
