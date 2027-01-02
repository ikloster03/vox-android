# Tasks: refactor-assistant-nav-and-settings-version

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `app-navigation` + `chat-ui`
- [x] `openspec validate refactor-assistant-nav-and-settings-version --strict`

## 2. Navigation model
- [x] `rootTabs` / `VoxBottomTabs`: только `chat` (label «Ассистент») и `settings`
- [x] Plan и Memory — nested (pill hidden); Back → Assistant/Chat
- [x] Deep links на Plan/Memory/Settings nested без крашей

## 3. UI
- [x] Overflow ⋮ на Chat: Clear chat / Memory / Plan; убрать DeleteSweep из шапки
- [x] Plan/Memory: TopAppBar + Back; completed/editor без регрессий
- [x] Версия: убрать из Permissions; футер внизу Settings hub
- [x] RU/EN строки для Assistant, меню, Planning, version a11y

## 4. Tests
- [x] Unit: 2 корневые вкладки; Plan/Memory не root; menu actions; version formatter
- [x] Release E2E smoke: обновить nav-контракты (2 tabs)
- [x] Settings version present / Permissions without version (policy/unit)

## 5. Verification
- [x] `openspec validate refactor-assistant-nav-and-settings-version --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
