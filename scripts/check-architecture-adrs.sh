#!/usr/bin/env bash
# Validate Architecture Decision Records under docs/architecture.
# Usage:
#   ./scripts/check-architecture-adrs.sh
#   ./scripts/check-architecture-adrs.sh docs/architecture/fixtures/invalid
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET="${1:-$ROOT/docs/architecture}"
PYTHON_SCRIPT="$ROOT/scripts/check_architecture_adrs.py"

if [[ ! -d "$TARGET" ]]; then
  echo "error: target directory not found: $TARGET" >&2
  exit 2
fi

if [[ ! -f "$PYTHON_SCRIPT" ]]; then
  echo "error: helper not found: $PYTHON_SCRIPT" >&2
  exit 2
fi

exec python3 "$PYTHON_SCRIPT" "$TARGET"
