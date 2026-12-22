#!/usr/bin/env bash
set -euo pipefail

echo "[JARVIS-VILLAIN] Running health check..."
BACKEND_URL="${BACKEND_URL:-http://127.0.0.1:8000}"

if curl -sf "${BACKEND_URL}/api/v1/health" | cat; then
  echo ""
  echo "[OK] Backend healthy at ${BACKEND_URL}"
else
  echo "[WARN] Backend unreachable at ${BACKEND_URL}. Android client can still run standalone with Firebase AI Logic."
fi
