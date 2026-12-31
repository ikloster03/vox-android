# Tasks: add-offline-sqlite-tasks

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas (`offline-tasks`, `default-apps`, `app-navigation`, `agent-tools`, `compact-list-ui`)
- [x] `openspec validate add-offline-sqlite-tasks --strict`

## 2. Shared SQLite (`:core-data`)
- [x] Module `:core-data` with `VoxLocalDbHelper` (`vox_local.db`) ready for Notes tables later
- [x] Schema `task_projects` + `tasks` (FK ON DELETE SET NULL)
- [x] `VoxTasksStore` CRUD / filters / completion / share text (+ in-memory for pure tests)

## 3. Default Tasks App = Vox
- [x] Soft/seed default `ru.vox.assistant` for `DefaultAppCategory.TASKS`
- [x] Known packages + picker include built-in Vox Tasks; override still works

## 4. Agent tools + prompts
- [x] `vox_tasks_create|list|update|delete|projects|share` in `BuiltinTools`
- [x] Delete task/project requires ConfirmationGuard
- [x] Wire in `AssistRuntime` / `VoxApp`; RU+EN system prompts prefer offline tools when default is Vox

## 5. UI tab «Задачи»
- [x] Root tabs: Assistant · Tasks · Settings; nested task editor hides pill
- [x] Project chips, compact rows (checkbox + share + delete confirm), FAB, top share/completed toggle
- [x] TalkBack RU/EN contentDescriptions + state announcements; i18n strings

## 6. Tests + verification
- [x] Unit: store, defaults→Vox, tools confirmation, prompt injection, nav 3 tabs
- [x] `openspec validate add-offline-sqlite-tasks --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
