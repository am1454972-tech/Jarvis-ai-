#!/usr/bin/env bash
set -euo pipefail

TARGET_REF="${1:-HEAD~1}"
echo "[JARVIS-VILLAIN] Safe rollback check for target: ${TARGET_REF}"
git status --short
echo "To rollback an isolated evolution branch, run:"
echo "  git checkout main && git branch -D evolution/<branch-name>"
echo "Or create a revert commit (preferred for shared history):"
echo "  git revert --no-edit ${TARGET_REF}"
