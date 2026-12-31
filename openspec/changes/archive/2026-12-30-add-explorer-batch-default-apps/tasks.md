# Tasks: add-explorer-batch-default-apps

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-explorer` (no duplicate overlay-stop delta; references PR #70)
- [x] `openspec validate add-explorer-batch-default-apps --strict`

## 2. Queue builder (pure, `:app`)
- [x] Build unique package queue from default-apps store in category order
- [x] Skip Vox-assigned categories (Tasks/Notes), unassigned, not installed, not launchable; log skip reasons
- [x] ETA estimate from per-app time budget × queue size
- [x] Unit tests: dedupe, skip Vox, skip missing/uninstalled/non-launchable

## 3. Sequential batch runner (`:app`)
- [x] `AppExplorerBatchSession` state machine: IDLE → RUNNING → COMPLETED | CANCELLED | INTERRUPTED
- [x] Strictly sequential; reuse single-app engine + budgets; read-only guarantees unchanged
- [x] Between apps: return Home/Vox, wait for target foreground before exploring
- [x] On per-app fail/timeout/stall: record FAILED/TIMEOUT and continue
- [x] Cancel via explorer UI Stop, user intervention, and **#70** `onStopRequested` / `VoxActionStop`
- [x] A11y death / process kill mid-batch → INTERRUPTED + partial summary; no auto-resume
- [x] Unit tests: success, failure-continue, cancel, interrupted, overlay-stop path

## 4. Summary + redaction
- [x] Combined summary entry per app: status, steps, duration, screens, recipes found
- [x] Shareable anonymized report file via `SelfCheckRedactor`-style scrubbing
- [x] Unit tests: summary formatting + redaction

## 5. Settings UI + TTS
- [x] «Исследовать все приложения по умолчанию» action + confirmation (list, count, ETA)
- [x] Live batch progress (N of M, label) + Stop; compact ≤2-line rows; forest-green theme
- [x] Short progress TTS for TalkBack; never dump nodes
- [x] RU/EN strings

## 6. Overlay Stop integration (reuse #70 only)
- [x] No duplicate Stop window / policy — use `ActionStopOverlay` / `VoxActionStop` from #70
- [x] `OverlayStopDispatcher` is the single `onStopRequested` handler for agent, explorer, batch and self-check
- [x] Tests: batch cancel via #70 hook; assert no duplicate Stop window or stop path

## 7. Verification
- [x] `openspec validate add-explorer-batch-default-apps --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
