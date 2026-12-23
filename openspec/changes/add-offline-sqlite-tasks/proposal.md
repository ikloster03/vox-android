# Proposal: Offline SQLite Tasks (Todo) tab + voice tools

## Why

Пользователь хочет встроенный офлайн-список задач Vox (SQLite), вкладку «Задачи» в нижней навигации, голос через нативные `vox_tasks_*` tools, и чтобы категория «Задачи» в «Приложения по умолчанию» по умолчанию указывала на Vox (`ru.vox.assistant`) — без MCP и без кликов по чужому UI. Схема БД должна быть переиспользуема для будущих «Заметок» (PR #3).

## What Changes

1. **`:core-data`** — общий `SQLiteOpenHelper` (`vox_local.db`) + таблицы `task_projects` / `tasks` + `VoxTasksStore` (CRUD, фильтры, share-text).
2. **Default Tasks App = Vox** — soft/seed default `ru.vox.assistant` для `DefaultAppCategory.TASKS`; пользователь может выбрать другое приложение.
3. **Нативные agent tools** — `vox_tasks_create|list|update|delete|projects|share`; delete (задач и проектов) через confirmation gate; RU/EN промпты: при дефолте Vox — сразу offline tools, не `open_app`.
4. **Вкладка «Задачи»** — root tabs: Ассистент · Задачи · Настройки; chips проектов, компактные строки, FAB, edit screen, share/delete + TalkBack RU/EN.
5. **Тесты** — store, defaults, tools/prompts, nav contracts, Release E2E ×2.

## Capabilities

- `offline-tasks` (new) — SQLite schema, store, UI tab, share formatting
- `default-apps` (modify) — TASKS defaults to Vox package
- `app-navigation` (modify) — three root tabs including Tasks
- `agent-tools` (modify) — `vox_tasks_*` + prompt policy
- `compact-list-ui` (modify) — Tasks list consumes compact row/FAB patterns

## Impact

New `:core-data` module; `:app` UI/nav/i18n/defaults; `:core-agent` tools + prompts + confirmation for project delete; unit + Release E2E. Не мержить без `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, `releaseE2eSmokeTest` ×2. Stacked on Assistant-nav PR (не на `main`).
