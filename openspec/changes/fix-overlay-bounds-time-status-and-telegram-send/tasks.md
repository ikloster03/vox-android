# Tasks: fix-overlay-bounds-time-status-and-telegram-send

## 1. OpenSpec
- [x] 1.1 Draft proposal + delta specs (`action-transparency`, `agent-tools`, `task-plan`, `telegram-automation`)
- [x] 1.2 `openspec validate --strict` for this change id

## 2. Overlay bounds (Bug 1)
- [x] 2.1 Fix `ActionOverlayGeometry.layoutPill` / related `coerceIn` so `max < min` or `screenW/H ≤ 0` never throws
- [x] 2.2 Ensure `HighlightView` constructs with zero/unknown size and attaches for RUNNING chrome
- [x] 2.3 Unit tests: zero/small bounds, regression for `maximum -155 < minimum 26`

## 3. Time fast-path → Plan COMPLETED (Bug 2)
- [x] 3.1 Local time/date success must not be treated as incomplete (`recordActionMemory` / handoff policy)
- [x] 3.2 `ActionStep` COMPLETED + Plan COMPLETED; ActionMemory `success=true` with no-UI-step skip
- [x] 3.3 Unit tests for handoff / orchestrator / plan completion path

## 4. Telegram Send honesty (Bug 3)
- [x] 4.1 Exclude Attach / media / mic / voice / emoji from Send matching; poll ~1.5–2s
- [x] 4.2 Geometric fallback: rightmost eligible after exclusions; a11y label first
- [x] 4.3 Post-send verify: composer empty OR fail; detect attach sheet; one retry; honest error
- [x] 4.4 Unit tests for exclusions, verify failure when text remains / attach opened

## 5. Verification
- [x] 5.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.2 `./gradlew releaseE2eSmokeTest` twice (both green)
- [ ] 5.3 Conventional Commits + PR against `main` (do not merge)
