## ADDED Requirements

### Requirement: Shared offline SQLite for Vox tasks
The system SHALL persist task projects and tasks in local SQLite (`vox_local.db`) via `SQLiteOpenHelper` in `:core-data`, offline-only, with schema reusable for future Notes tables.

#### Scenario: Create project and task offline
- **WHEN** the user or agent creates a project «Работа» and a task with title, description, and deadline
- **THEN** both rows are stored locally and survive process restart without network

#### Scenario: Schema covers projects and task fields
- **WHEN** the database is created
- **THEN** it includes `task_projects` (id, unique name, created_at_ms, sort_order) and `tasks` (id, title, description, project_id, is_completed, start/end/deadline ms, created/updated/completed timestamps)

#### Scenario: Deleting a project nulls task project_id
- **WHEN** a project that has tasks is deleted
- **THEN** those tasks remain and their `project_id` becomes null

### Requirement: VoxTasksStore repository
The system SHALL expose `VoxTasksStore` with CRUD for projects and tasks, filtering by project / status / query / due window, completion toggle, and plain-text export for sharing.

#### Scenario: Filter active tasks by project and query
- **WHEN** the store is asked for active tasks in project «Дом» matching query «молоко»
- **THEN** only matching incomplete tasks in that project are returned

#### Scenario: Share text includes key fields
- **WHEN** share formatting runs for a task with title, description, project, start, end, and deadline
- **THEN** the export text includes those fields in a concise human-readable form

### Requirement: Tasks root tab UI with TalkBack
The app SHALL add a root «Задачи» / «Tasks» tab with project chips, compact task rows, FAB, list share / completed toggle, edit screen, delete confirmation, and RU+EN TalkBack labels on icon controls.

#### Scenario: Complete via checkbox
- **WHEN** TalkBack activates the task checkbox
- **THEN** the task toggles completion and the state is announced as completed or active

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a task
- **THEN** a confirmation dialog appears and the task is removed only after confirm

#### Scenario: Compact row shows title and metadata
- **WHEN** a task has a project and deadline
- **THEN** line 1 shows the title and line 2 shows compact project/deadline metadata
