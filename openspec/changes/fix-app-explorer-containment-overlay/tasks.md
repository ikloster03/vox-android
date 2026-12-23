# Tasks: fix-app-explorer-containment-overlay

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-explorer`
- [x] `openspec validate fix-app-explorer-containment-overlay --strict`

## 2. Containment (`:feature-a11y`)
- [x] Extend explorer models (bounds, driver `openApp` / wait helpers)
- [x] `ExplorerActionGuard`: wrong-package, system-bar, foreground mismatch refusals
- [x] `AppExplorerEngine`: wait for target foreground; filter nodes; pre-click checks; depth-aware Back; external-exit recovery (≤1 Back + `openApp`, 2 retries → PARTIAL); no gesture outside target
- [x] Service/driver: explorer snapshot prefers `targetPackage`; explorer click without blind status-bar gesture fallback
- [x] Unit tests: refuse foreign packages / system bars; no Back at depth 0; recover via `openApp` not Back spam

## 3. Overlay + return (`:app`)
- [x] `AppExplorerSession`: overlay ON at start, OFF in `finally`; deep-link to Explored Apps; completion banner + TTS callback
- [x] `MainActivity` / nav: intent extra + `onNewIntent` → `APP_EXPLORER`; list shows completion banner
- [x] Strings RU/EN for exploring / done / stopped / partial (via `ExplorerCompletionCopy`)
- [x] Unit tests: overlay lifecycle; completion navigation + report emission

## 4. Verification
- [x] `openspec validate fix-app-explorer-containment-overlay --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
