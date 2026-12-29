# Tasks: fix-explorer-stall-status-budget

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-explorer`
- [x] `openspec validate fix-explorer-stall-status-budget --strict`

## 2. Structural fingerprint (`:feature-a11y`)
- [x] `ExplorerStructuralFingerprint` ignoring numeric/time text, charts,
      liveRegion, progress bars; base on class/viewId/clickable/scrollable
- [x] Wire into screen signature and settle fingerprint
- [x] Stall detection on settled taps; progress = new structural screen or recipe
- [x] Populate `isLiveRegion` (and progress/chart via class) from a11y tree
- [x] Settle: after max wait, proceed (no infinite wait on animating UI)
- [x] Unit test: Ottai-like fixture (changing glucose + chart) → same
      structural fingerprint; settle caps; no false new-screen from text churn

## 3. Status consistency (`:feature-a11y` + `:app`)
- [x] Time budget → `BUDGET_REACHED` detail=`time_budget_reached`
- [x] Genuine stall → `FAILED` detail=`stall`
- [x] Remove `TIMEOUT` from enum, report paths, UI strings
- [x] Batch `COMPLETED_WITH_ERRORS` when any FAILED or LOST_APP
- [x] Aggregation unit tests (incl. stall → errors)

## 4. Step budget (`:feature-a11y` + `:app`)
- [x] Check budget before each exploration action; `steps <= limit`
- [x] Track `recoverySteps` separately; report `recovery_steps=` when > 0
- [x] Unit test: limit 30 never yields steps > 30; recovery counted apart

## 5. Verification
- [x] `openspec validate fix-explorer-stall-status-budget --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
- [x] PR vs main with Device Verification Checklist (DO NOT merge)
