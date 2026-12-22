# Tasks: add-default-apps-settings

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `default-apps`, `app-navigation`, `agent-tools`
- [x] `openspec validate add-default-apps-settings --strict`
- [x] Category «Время и часы» in proposal / default-apps / agent-tools deltas

## 2. Domain + storage + catalog
- [x] `DefaultAppCategory` (incl. CLOCKS), `DefaultAppSelection`, `DefaultAppsStore` (SharedPreferences + StateFlow)
- [x] `InstalledAppsCatalog` (все launchable + recommended ranking + search; SET_ALARM / SET_TIMER)
- [x] `<queries>` для mailto / tel / SEND / calendar / clocks (+ известные пакеты)
- [x] Wire store in `VoxApp`

## 3. Settings UI
- [x] Route `default_apps` (+ picker `default_app_picker/{category}`) in `VoxNavigation`
- [x] Hub row «Приложения по умолчанию»
- [x] Categories screen + picker screen (search, «Не выбрано», Подходящие / Все)
- [x] TalkBack semantics, strings, MaterialTheme.colorScheme only

## 4. Agent integration
- [x] Prompt block formatter + `defaultAppsProvider` on `AgentOrchestrator`
- [x] Update `DEFAULT_SYSTEM_PROMPT` / `send_telegram_message` description for default-vs-ask policy
- [x] Prefer default notes package in `NotesCreator` / wiring
- [x] Wire provider in `DefaultAssistRuntimeHost` (+ CommandTest if needed)

## 5. Tests
- [x] Unit: store save/read/clear + uninstalled app handling (+ clocks)
- [x] Unit: catalog ranking / search (+ clocks packages)
- [x] Unit: prompt includes defaults; explicit app wins; no ask when default set
- [x] Update nav / Release E2E hub destination counts

## 6. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
