# Tasks: fix-alarm-timer-ui-confirm

## 1. OpenSpec
- [x] proposal.md / tasks.md / capability deltas
- [x] `openspec validate --strict`

## 2. Post-launch verification for set_alarm / set_timer
- [x] `AlarmClockUiClassifier` — confirmation form vs clock list/timer vs no clock UI
- [x] Wait (~2s) via `ScreenSnapshotWaiter` / polling when a11y is active
- [x] Structured tool results: `UI_CONFIRMATION_REQUIRED` + snapshot; list verify; silent SKIP_UI
- [x] Wire in `AssistRuntime` + `CommandTestScreen`; prefer `EXTRA_SKIP_UI=true`
- [x] Localized RU/EN copy + string resources (`values` / `values-ru`)
- [x] Unit tests: confirmation UI, silent no-UI, message markers

## 3. Agent system prompt RU/EN
- [x] Never claim alarm/timer saved until verified
- [x] On confirmation UI — click ✓/Save/OK, then `read_screen` list check
- [x] Honest failure reporting if confirm/find fails
- [x] Unit tests assert prompt markers (RU + EN)

## 4. Installed apps catalog
- [x] `com.ottai.seas` in `BLOOD_GLUCOSE`; `com.fitbit.FitbitMobile` in `HEALTH`
- [x] Unit test recommended packages

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
