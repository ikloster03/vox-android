# Tasks: fix-false-no-screen-access

## 1. OpenSpec
- [x] proposal.md / tasks.md / capability deltas
- [x] `openspec validate --strict`

## 2. Prompt + orchestrator nudge
- [x] `DEFAULT_SYSTEM_PROMPT`: полный доступ через open_app/read_screen/ui_action; open_app для данных из приложений; запрет ложного «нет доступа»
- [x] `CallActionHeuristics.claimsMissingScreenAccess` + `SCREEN_ACCESS_TOOL_REMINDER`
- [x] Single-retry nudge в `runReactLoop` при a11y available + tools=[] + denial text
- [x] Unit tests: retry once; no infinite loop if model still refuses

## 3. HyperOS / shallow window pick
- [x] `AccessibilityWindowPicker`: demote miui.systemui.plugin / overlay / thin system windows
- [x] `VoxAccessibilityService.preferredRootSelection`: pass nodeCountHint / shallow package
- [x] Unit test: miui island does not beat TYPE_APPLICATION with content

## 4. Human step TTS
- [x] `ToolCallFormatter` / `ActionStepSpeechFormatter`: displayName for open_app; no «элемент N»; «Нажимаю кнопку» fallback
- [x] `AssistRuntime` (+ Test screen): resolve app label and node label **before** `noteToolStep`
- [x] Unit tests for spoken phrases

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
