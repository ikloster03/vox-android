# Tasks: add-action-recipe-record-replay

## 1. OpenSpec

- [x] 1.1 Draft proposal, delta specs, tasks
- [x] 1.2 Validate with `openspec validate add-action-recipe-record-replay --strict`

## 2. Model + store extensions

- [x] 2.1 Extend `ActionRecipe` / `ActionRecipeStep` (`intentKey`, slots, counts, `appVersionCode`, `lastUsedAt`, `slotName`/`argValue`)
- [x] 2.2 Store helpers: `recordSuccess`, `recordFailure` (auto-disable at `failCount >= 3`), heal upsert
- [x] 2.3 Unit tests: persistence of new fields, failCount disable, legacy JSON load

## 3. Recorder + selector / slots policy

- [x] 3.1 `ActionNodeSelectorFactory` from matched `DistilledNode` (staticText rules)
- [x] 3.2 `ActionSlotParameterizer` + intentKey template from user query
- [x] 3.3 `ActionRecipeRecorder` buffer; skip destructive / interrupted / non-UI
- [x] 3.4 Wire capture after successful `open_app` / `ui_action` in AssistRuntime
- [x] 3.5 Unit tests: selectors, slots, skip destructive/failed

## 4. Matcher + replayer + fallback heal

- [x] 4.1 `ActionRecipeMatcher` (`intentKey` + package / DefaultAppsStore + required slots)
- [x] 4.2 `ActionRecipeReplayer` via `NodeRematchPolicy` + `ScreenSnapshotWaiter`; overlay/TTS/pause
- [x] 4.3 LLM fallback with completed-steps context; never blind-click
- [x] 4.4 Self-heal on successful fallback; auto-disable at 3 fails
- [x] 4.5 Wire in `AgentSessionController.runTurn` before `handleUserText`
- [x] 4.6 Unit tests: match, replay without LLM, fallback context, heal, disable

## 5. UI «Память → Действия»

- [x] 5.1 List/detail: success/fail, enabled vs disabled-by-errors, app version, slots, steps
- [x] 5.2 Strings + TalkBack ≥ 48.dp; formatting unit tests

## 6. Verification

- [x] 6.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 6.2 `./gradlew releaseE2eSmokeTest` ×2
- [x] 6.3 Conventional commits + PR to `main` (do not merge)
