# Tasks: add-overlay-stop-button

## 1. OpenSpec
- [x] 1.1 proposal.md / tasks.md / deltas `action-transparency`, `task-plan`
- [x] 1.2 `openspec validate add-overlay-stop-button --strict`

## 2. Stop button window + policy
- [x] 2.1 Pure `ActionStopOverlayPolicy` (title `VoxActionStop`, touchable flags, ≥56dp, bottom-end layout with `safeCoerceIn`, alpha 60–70%)
- [x] 2.2 `ActionStopOverlay` — separate `TYPE_ACCESSIBILITY_OVERLAY` from AccessibilityService context; TalkBack label «Остановить агента»; idempotent show/hide; catch WindowManager failures
- [x] 2.3 Couple visibility to highlight session visibility (show with RUNNING chrome / App Explorer / Self-Check overlay; hide immediately on pause/complete/fail/cancel/hide)
- [x] 2.4 Exclude stop + highlight titles/own package from window picker / distillation / tap targets; add guard test
- [x] 2.5 Suppress stop window during vision screenshot capture with highlight

## 3. Stop action wiring
- [x] 3.1 `ActionAutomationHooks.onStopRequested` + `ActionRunState.CANCELLED` / tracker `cancel()`
- [x] 3.2 `PlanTaskStatus.CANCELLED` + repository mark; Plan UI treats as closed (not resumable)
- [x] 3.3 `AgentSessionController.stopByUserOverlayButton()` — cancel job, stop TTS, mic stays off, no retry, drop late results; log `agent stopped by user (overlay button)`; speak «Остановлено»
- [x] 3.4 Fan-out: stop App Explorer / Self-Check when those sessions are active; Stop must not go through auto-pause path

## 4. Unit tests
- [x] 4.1 Visibility tied to task/overlay state (running vs completed/paused/cancelled)
- [x] 4.2 Stop cancels loop / sets CANCELLED / no retry
- [x] 4.3 Overlay windows excluded from read_screen / tap targets
- [x] 4.4 Layout clamping for tiny / inverted ranges

## 5. Verification
- [x] 5.1 `openspec validate add-overlay-stop-button --strict`
- [x] 5.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.3 `./gradlew releaseE2eSmokeTest` ×2
