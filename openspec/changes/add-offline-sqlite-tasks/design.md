# Design: Offline SQLite Tasks

## Shared database

- New Android library `:core-data` owns `VoxLocalDbHelper` (`SQLiteOpenHelper`, db name `vox_local.db`, version 1).
- Tables for this change: `task_projects`, `tasks`. Version bumps later add `notes` without a second DB file.
- No Room (not in repo catalog); keep zero extra binary weight.

## Store API

`VoxTasksStore` exposes projects/tasks CRUD, filters (project, active/completed, due/query), toggle complete, and `formatShareText(...)` for one task or a filtered list. `InMemoryVoxTasksStore` mirrors behavior for JVM unit tests; `SqliteVoxTasksStore` is the production path (Robolectric optional).

## Default Tasks = Vox

`DefaultAppsStore.get/resolve/promptEntries` treat unset `TASKS` as soft default `ru.vox.assistant` / label «Vox». Explicit user override persists. Clearing TASKS restores the soft Vox default (not «ask every time»), matching product “out of the box = Vox”.

## Agent tools

Lambdas in `BuiltinTools.defaultRegistry`; app wires `VoxTasksStore` + share intent bridge. `vox_tasks_delete` is `SENSITIVE`. `vox_tasks_projects` with `action=delete` is treated as destructive via ConfirmationGuard argument inspection. Date/time args: ISO-8601 or simple local RU/EN phrases in device zone (Europe/Moscow fallback helpers).

## Navigation

`rootTabs` / `VoxBottomTabs`: `chat`, `tasks`, `settings`. Task editor route nested under Tasks; pill hidden on nested editor (same as Plan/Memory). Notes will insert after Tasks later.
