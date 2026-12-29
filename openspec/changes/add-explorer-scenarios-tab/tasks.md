# Tasks: add-explorer-scenarios-tab

## 1. OpenSpec
- [x] proposal.md / design.md / tasks.md / delta `app-explorer`
- [x] `openspec validate add-explorer-scenarios-tab --strict`

## 2. SQLite + store (`:core-data`)
- [x] DB v3: `scenario_prefs` + `custom_scenarios` tables; `onUpgrade` from 2
- [x] `SqliteScenarioStore` (enable flags, custom CRUD)
- [x] Migration test v2→v3 preserves tasks/notes; fresh v3 creates scenario tables

## 3. Models + builtin packs (`:app`)
- [x] Scenario / step / result / cleanup status models
- [x] Versioned `BuiltinScenarioPacks` with RU/EN titles
- [x] Clocks pack (alarm/timer/stopwatch/worldclock + cleanup)
- [x] Safe non-sending packs for other default-app categories
- [x] Registry merge (builtin + prefs + customs); unit tests

## 4. Runner + safety + report (`:app`)
- [x] `ScenarioBatchSession` state machine (pass/fail/skip/unsupported, cleanup-on-fail, Stop cancel)
- [x] Queue: single / category / all enabled; reuse default-apps assignment rules
- [x] Delete confirmation listing artifacts; delete only run-created; skip if unidentifiable
- [x] Mutating cleanup always attempted; leftovers reported honestly
- [x] Overlay Stop + mic off; anonymized shareable report via SelfCheckRedactor
- [x] Wire into `OverlayStopDispatcher` / `VoxApp`
- [x] Unit tests: runner, delete safety, report redaction, clock verifier fixtures

## 5. Settings UI + i18n
- [x] Explorer tabs «Исследование | Сценарии»
- [x] Grouped compact rows + enable switch; edit sheet; custom trash+confirm
- [x] FAB + `VoxQuickAddSheet` (title, prompt, category, voice)
- [x] Run one / run category / run all enabled + progress + Stop
- [x] RU/EN strings; TalkBack semantics; forest-green theme only

## 6. Verification
- [x] `openspec validate add-explorer-scenarios-tab --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
- [x] PR vs `main` with Device Verification Checklist; do not merge
