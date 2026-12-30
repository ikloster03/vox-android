# Proposal: App Explorer Mode (PR #3)

## Why

The ReAct agent often wastes steps rediscovering tabs, menus, and button labels in apps it has already opened. Users need a **read-only** «Режим исследователя приложений» that crawls an app’s accessibility tree once, persists a compact UI map keyed by package + **app version**, and injects that map into the agent prompt only while the installed `versionCode` still matches — never after an update (stale layouts mislead the agent).

## What Changes

1. **`AppUiMap` persistence** (`:app`) — JSON store of explored apps: package, label, `appVersionCode` / `appVersionName`, status, screens with interactive elements and safe transitions, plus a token-efficient `promptSummary`. Version mismatch marks the map **outdated** and blocks prompt injection; Settings offers re-run / delete (with confirmation). Uninstalled packages are handled without crashes.
2. **Read-only crawler** (`:feature-a11y`) — `ExplorerActionGuard` + `AppExplorerEngine`: BFS/DFS bounded (~30 steps / ~60s), cancellable, never types/toggles/passwords/mutating keywords (RU+EN denylist), refuses sensitive packages (reuse `VisionSecurityGuard` denylist), backs out of package exits. No TTS dump of all nodes.
3. **Settings UI** (`:app`) — hub row «Исследователь приложений», compact explored list (≤2 lines) with refresh + trash, detail screen, FAB → app picker (search, block sensitive), live progress + Stop.
4. **ReAct integration** (`:core-agent`) — when the foreground/target package has an **up-to-date** map, inject `promptSummary`; outdated maps are never injected (optional one-line invalidation hint).

## Capabilities

- `app-explorer` (add) — store, version awareness, guard, engine, Settings surfaces
- `agent-tools` (modify) — prompt injection of up-to-date UI maps

## Impact

`:feature-a11y` (guard + engine), `:core-agent` (prompt provider), `:app` (store, Settings, AssistRuntime wiring, strings). Release E2E stays deterministic. Secure Vision (PR #2) and goal-driven ReAct (PR #1) remain unchanged.
