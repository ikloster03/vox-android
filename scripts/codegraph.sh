#!/usr/bin/env bash
# Build or refresh the local CodeGraph index for vox-android (Kotlin multi-module).
# Index lives in .codegraph/ (gitignored). Prefer graph queries over full-tree reads.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

CMD="${1:-index}"

if ! command -v codegraph >/dev/null 2>&1; then
  echo "codegraph CLI not on PATH; using npx @colbymchenry/codegraph" >&2
  run() { npx --yes @colbymchenry/codegraph "$@"; }
else
  run() { codegraph "$@"; }
fi

case "$CMD" in
  init)
    run init --local-only
    ;;
  index|update|refresh)
    if [ ! -d .codegraph ]; then
      run init --local-only
    else
      run index
    fi
    ;;
  status)
    run status || true
    ;;
  *)
    echo "Usage: $0 [init|index|status]" >&2
    exit 2
    ;;
esac

echo "CodeGraph ready. Agents: use MCP codegraph_explore (see .cursor/mcp.json) before broad file crawls."
