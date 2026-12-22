# Tasks: add-app-navigation-recovery

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas для `telegram-automation` и `agent-tools`
- [x] `openspec validate add-app-navigation-recovery --strict`

## 2. Pure recovery helpers (`feature-a11y`)
- [x] `TelegramChatContext`: уже в целевом чате (заголовок + message EditText)
- [x] `AppNavigationRecovery`: Back unwind (≤3) + Clean Relaunch (ровно 1 повтор)
- [x] `ScreenFailureContext`: структурированное описание экрана при сбое
- [x] `VoxAccessibilityService.performGlobalBack/Home`
- [x] `AppLauncher.relaunchClean` (CLEAR_TOP | RESET_TASK_IF_NEEDED)

## 3. Wire into TelegramAdapter + agent
- [x] Context inspection перед поиском; recovery при провале навигации
- [x] Логи `I/Recovery: ...`
- [x] `ui_action` → `navigate_back` / `back`
- [x] Обновить `DEFAULT_SYSTEM_PROMPT` и описание `ui_action`

## 4. Unit tests
- [x] Быстрый путь «уже в целевом чате»
- [x] Back-откат: успех на 1-м / 2-м Back
- [x] Clean Relaunch: ровно 1 повтор, без зацикливания
- [x] Структурированный контекст при исчерпании
- [x] System prompt содержит recovery-инструкцию

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
