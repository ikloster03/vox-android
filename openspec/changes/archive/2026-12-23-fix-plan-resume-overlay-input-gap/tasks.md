# Tasks: fix-plan-resume-overlay-input-gap

## 1. OpenSpec

- [x] 1.1 Draft proposal, delta specs, tasks
- [x] 1.2 `openspec validate fix-plan-resume-overlay-input-gap --strict`

## 2. Chat / nav gap

- [x] 2.1 Add `ABOVE_PILL_GAP_DP` (~12) and fold navigation-bar inset into content bottom padding when pill visible
- [x] 2.2 Keep IME contract: pill hidden + `imePadding()` when keyboard open
- [x] 2.3 Unit tests for gap constants / content padding policy

## 3. Plan resume without duplicates

- [x] 3.1 Pass `planTaskId` through `submit` → `beginUserTask`; reuse task details for tracker
- [x] 3.2 `prepareUiResume` must not supersede/pause the same task; strip nested «Уже сделано ранее»
- [x] 3.3 Voice `resumePlanTask` same reuse contract
- [x] 3.4 Unit tests: UI/voice resume → one task `IN_PROGRESS` then `COMPLETED`; no instruction dupes

## 4. Auto-pause + overlay

- [x] 4.1 Remove `TYPE_VIEW_SCROLLED` from user-intervention triggers
- [x] 4.2 Overlay visible only while `RUNNING`; immediate detach on PAUSED/IDLE/fail/cancel
- [x] 4.3 Unit tests: scrolled ignored; overlay hidden on PAUSED

## 5. Plan card actions + delete

- [x] 5.1 Two-row / FlowRow button layout; ≥48.dp targets; TalkBack labels
- [x] 5.2 Delete any status; cancel active run + clear overlay for IN_PROGRESS/PAUSED
- [x] 5.3 Unit tests for delete of PAUSED and IN_PROGRESS

## 6. Typing lag cleanup

- [x] 6.1 Guaranteed overlay detach (no stuck View)
- [x] 6.2 Own-package events skipped (existing); overlay no longer lingers after pause

## 7. Verification

- [x] 7.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 7.2 `./gradlew releaseE2eSmokeTest` ×2
- [x] 7.3 PR to `main` (do not merge) — https://github.com/ikloster03/vox-android/pull/27
