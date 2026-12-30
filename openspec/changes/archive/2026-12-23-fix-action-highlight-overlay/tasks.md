## 1. OpenSpec

- [x] 1.1 Scaffold `fix-action-highlight-overlay` (proposal, tasks, delta spec)
- [x] 1.2 `openspec validate fix-action-highlight-overlay --strict`

## 2. Overlay attach + visuals + diagnostics

- [x] 2.1 Fix `ActionHighlightOverlay` to use AccessibilityService context/WM (never applicationContext)
- [x] 2.2 Stronger perimeter/target/chip; main-thread attach/detach; tear-down unchanged
- [x] 2.3 Log attach/show/update/hide/error/skip into `VoxDebugLog` (`ActionOverlay`)
- [x] 2.4 Pure `ActionOverlayWindowPolicy` + unit tests

## 3. Execution paths + Test screen

- [x] 3.1 Wire CommandTestScreen through tracker (`beginUserTask` / `noteToolStep` / finish)
- [x] 3.2 Probe button «Проверить подсветку» → temporary overlay + diagnostic lines
- [x] 3.3 Report click bounds into tracker via `ActionAutomationHooks`

## 4. Verification

- [x] 4.1 Unit tests for policy, tracker target/update, ActionOverlay diagnostics export
- [x] 4.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 4.3 `./gradlew releaseE2eSmokeTest` ×2
