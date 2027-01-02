# offline-tasks Specification

## Purpose

Built-in offline Vox Tasks: local SQLite projects/tasks, the Tasks tab, and native `vox_tasks_*` voice tools when Vox is the default Tasks app.

## Requirements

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

### Requirement: Todoist-style Tasks views on Vox palette
The Tasks tab SHALL keep the 4-tab bottom nav and use Todoist-inspired views on Vox `colorScheme` only (never Todoist blue): header with view title + overflow actions, pills for Inbox / Today / Upcoming / projects / + Project. Offline store, `vox_tasks_*` tools, and Default Tasks App = Vox MUST stay intact.

#### Scenario: Inbox shows unassigned only
- **WHEN** the user selects «Входящие»
- **THEN** only incomplete tasks with no project are listed (unless completed visibility is enabled)

#### Scenario: Today and Upcoming filter by deadline
- **WHEN** the user selects «Сегодня» or «Предстоящее»
- **THEN** the list shows tasks whose deadline falls on the local calendar day or after the end of today respectively

#### Scenario: Project pill filters by project
- **WHEN** the user selects a project pill
- **THEN** only tasks in that project are listed

### Requirement: Todoist-style task rows and detail sheet
Task rows SHALL be rounded cards with a circular checkbox, title ≤2 lines, optional subtitle. Row tap MUST open a Vox-colored ModalBottomSheet (project chip, editable title, dates, description/share/delete-with-confirm). The FAB MUST sit above the pill and open Quick-Add.

#### Scenario: Checkbox completes task
- **WHEN** TalkBack or the user activates the circular checkbox
- **THEN** completion toggles and TalkBack state describes completed vs active

#### Scenario: Detail sheet delete confirms
- **WHEN** the user chooses Delete from the task detail sheet
- **THEN** a confirmation dialog is required before the task is removed

#### Scenario: FAB clears pill and opens Quick-Add
- **WHEN** the user is on the Tasks tab with the floating pill visible
- **THEN** the primary FAB sits above the pill and opens `VoxQuickAddSheet`

### Requirement: Personal task presentation continuity

Vox SHALL preserve task filters, draft state and single execution of user actions across lifecycle changes.

#### Scenario: The user submits quick add and rotates before the write finishes
- **WHEN** the user submits quick add and rotates before the write finishes
- **THEN** one task appears in the intended project with the original due time

#### Scenario: A filtered view resumes after a voice edit
- **WHEN** a filtered view resumes after a voice edit
- **THEN** the list reflects the latest stored state without replaying deletion or resetting the chosen filter
