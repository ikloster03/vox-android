# Proposal: Assistant tab + Settings version footer

## Why

Нижнее меню сейчас держит четыре корневые вкладки — «Чат», «План», «Память», «Настройки». Пользователь хочет один корневой «Ассистент» (чат по центру) с overflow-меню для очистки чата / памяти / планирования, чтобы позже добавить «Задачи» и «Заметки» без перегруза pill. Версия приложения сейчас спрятана в «Разрешениях»; её нужно показывать внизу корневых «Настроек».

## What Changes

1. **Корневые вкладки** — ровно две: «Ассистент» (маршрут `chat`) и «Настройки»; «План» и «Память» убираются из нижней pill. Структура остаётся расширяемой для будущих корневых «Задачи» / «Заметки».
2. **Overflow ⋮ на экране чата** — в правом верхнем углу капсулы заголовка: «Очистить чат» (с подтверждением), «Память», «Планирование». Отдельная кнопка очистки в шапке удаляется.
3. **Вложенные Plan / Memory** — открываются из меню; TopAppBar Back и system Back возвращают в «Ассистент»/чат; nested completed/editor маршруты без регрессий; floating pill скрыта на Plan/Memory и их nested.
4. **Версия приложения** — убрать с экрана «Разрешения»; показать внизу корневого хаба «Настройки» в формате `Vox v{versionName} ({versionCode})` с TalkBack `contentDescription` и отступом над pill.
5. **i18n + тесты** — RU/EN строки; unit/Release E2E на 2 вкладки, меню ассистента, размещение версии.

## Capabilities

- `app-navigation` (modify) — корневые вкладки Assistant+Settings; Plan/Memory как nested; версия на Settings hub
- `chat-ui` (modify) — overflow-меню ассистента вместо кнопки clear в шапке

## Impact

Compose UI / маршруты в `:app` (`VoxNavigation`, `TelegramBottomBar`, `MainActivity`, `ChatScreen`, `PlanScreen`, `MemoryScreen`, `SettingsHubScreen`, `SetupScreen`), строки, unit и Release E2E smoke. Агент / STT / overlay не меняются. Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
