# Tasks: fix-alarm-toggle-verification

## 1. OpenSpec
- [x] 1.1 Draft proposal + delta specs (`accessibility-snapshot`, `agent-tools`, `action-transparency`)
- [x] 1.2 `openspec validate --strict` for `fix-alarm-toggle-verification`

## 2. Idempotent set_toggle
- [x] 2.1 Pure `ToggleSetPolicy`: read before, click only if differs, verify after
- [x] 2.2 Parse `set_toggle` / `ensure_checked` + desired `checked` in `UiActionArgsParser`
- [x] 2.3 Wire into `AssistRuntime` ui_action; return `{before,after,desired,verified}`
- [x] 2.4 Strengthen `checked` on toggle classes / stateDescription in distiller
- [x] 2.5 Update `ui_action` tool schema + description

## 3. Anti-flap guard
- [x] 3.1 Pure `ToggleFlapGuard` keyed by row identity (time/row/bounds)
- [x] 3.2 Reset on `beginUserTask`; log `toggle flap blocked` and refuse further flips

## 4. Alarm goal verification
- [x] 4.1 Pure `AlarmGoalVerifier` + `AlarmGoalParser` (поставь/включи/выключи/отмени)
- [x] 4.2 «Отмени» = switch OFF (not delete); «этот» uses prior alarm time context
- [x] 4.3 End-of-turn gate: override false success with honest partial; one set_toggle retry path
- [x] 4.4 Prompt + Clock guidance (dedupe existing one-off → enable; FAB/set_alarm to create)

- [x] 4.5 Open and scroll the alarm list during verification; gate recipe replay
- [x] 4.6 Reuse an existing one-off alarm in `set_alarm`; idempotent recipe replay

## 5. Label / occlusion
- [x] 5.1 `ClickTargetLabelPolicy` — one human label (row time) for TTS + overlay
- [x] 5.2 `ClickOcclusionPolicy` — refuse bottom tab / FAB-overlapped switch targets
- [x] 5.3 Pass highlight label into `performSemanticClick`

## 6. Tests
- [x] 6.1 Idempotent toggle: already ON → no click; OFF → click → verified ON; no-change → verified=false
- [x] 6.2 Flap guard blocks ≥2 flips
- [x] 6.3 Alarm goal verifier (exists+ON pass; exists+OFF fail honest; missing fail)
- [x] 6.4 FAB occlusion + label consistency
- [x] 6.5 JVM fixture of Xiaomi Clock alarm list matching diagnostics screenshot

## 7. Verification
- [x] 7.1 `openspec validate --strict`
- [x] 7.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 7.3 `./gradlew releaseE2eSmokeTest` twice (both green)
- [x] 7.4 PR against `main` (do not merge); Device Verification Checklist in body
