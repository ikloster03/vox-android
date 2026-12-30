# Tasks: add-app-explorer-mode (PR #3)

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-explorer` + `agent-tools`
- [x] `openspec validate add-app-explorer-mode --strict`

## 2. Data model & store (`:app`)
- [x] `AppUiMap` / `ExploredScreen` / `ExplorationStatus` + compact `promptSummary` builder
- [x] `AppUiMapStore` JSON persist (save, list, upsert on re-run, delete)
- [x] Version helpers: record `longVersionCode` + `versionName`; outdated when installed code differs; uninstalled → graceful
- [x] Unit tests: store CRUD, overwrite, version invalidation

## 3. Read-only engine (`:feature-a11y`)
- [x] `ExplorerActionGuard`: mutating RU/EN keywords, checkable/editable/password, sensitive packages
- [x] `AppExplorerEngine`: bounded BFS, Back unwind, external-package bounce, cancel, step/time limits
- [x] Unit tests with fake tree driver

## 4. Settings UI (`:app`)
- [x] Hub row + routes (list / detail / picker / progress)
- [x] Compact rows (≤2 lines), refresh, delete+confirm, FAB picker, Stop
- [x] Sensitive packages filtered/unavailable in picker
- [x] Navigation + string resources RU/EN; update nav unit tests

## 5. Agent prompt injection (`:core-agent`)
- [x] Provider injects up-to-date `promptSummary` only
- [x] Outdated map skipped (+ optional one-line hint)
- [x] AssistRuntime wires store + foreground package
- [x] Unit tests for injection / skip

## 6. Verification
- [x] `openspec validate add-app-explorer-mode --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
