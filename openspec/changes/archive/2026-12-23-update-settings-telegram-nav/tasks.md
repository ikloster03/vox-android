# Tasks: update-settings-telegram-nav

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-navigation`
- [x] `openspec validate update-settings-telegram-nav --strict`

## 2. Navigation model
- [x] Вынести маршруты / корневые вкладки / `showsBottomBar` в тестируемый объект
- [x] Корневые вкладки: только `chat` и `settings`
- [x] Вложенные: `permissions`, `models`, `llm`, `test` (из хаба)

## 3. UI
- [x] Плавающая капсула Telegram-style (2 вкладки, a11y Role.Tab)
- [x] Хаб «Настройки» с 4 ссылками
- [x] Перенос содержимого Setup → «Разрешения»
- [x] TopAppBar + Back на подэкранах; скрытие капсулы
- [x] Отступ контента под капсулой

## 4. Tests
- [x] Unit: 2 корневые вкладки; 4 hub destinations; bottom bar visibility
- [x] Release E2E smoke: структура навигации без флапов
- [x] Обновить строки / любые затронутые тесты

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
