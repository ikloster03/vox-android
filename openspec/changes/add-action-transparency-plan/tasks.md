## 1. OpenSpec

- [x] 1.1 Scaffold change `add-action-transparency-plan` with proposal, tasks, design, delta specs
- [x] 1.2 Validate with `openspec validate add-action-transparency-plan --strict`

## 2. Action transparency (a11y + tracker)

- [x] 2.1 `ActionHighlightOverlay` View + attach/detach from `VoxAccessibilityService` with TalkBack-safe flags
- [x] 2.2 Ensure window picker / distiller ignore own overlay package
- [x] 2.3 `VoxActionMarker.markVoxAction` around click / setText / gesture / global / openApp
- [x] 2.4 User-intervention detection → auto-pause
- [x] 2.5 `ActionExecutionTracker` + human step phrases + VoxDebugLog tags
- [x] 2.6 Wire tracker into AssistRuntime / agent session; barge-in stop for step TTS

## 3. Plan repository + UI + nav

- [x] 3.1 `PlanTask` model + `PlanRepository` (JSON file, StateFlow)
- [x] 3.2 Plan screen (sections, add/edit/delete/resume, TalkBack)
- [x] 3.3 Bottom pill: Chat / Plan / Settings + badge; update navigation tests

## 4. Voice tools + prompt

- [x] 4.1 Register plan/pause/resume/last-action tools (delete = SENSITIVE)
- [x] 4.2 Update `DEFAULT_SYSTEM_PROMPT` and `ToolCallFormatter`
- [x] 4.3 Wire AssistRuntime + CommandTestScreen

## 5. Tests & verification

- [x] 5.1 Unit tests: tracker / auto-pause / PlanRepository / tools sensitivity / step phrases / nav
- [x] 5.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.3 `./gradlew releaseE2eSmokeTest` ×2
