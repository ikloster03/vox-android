# task-plan Specification

## Purpose

Persistent Plan task store, Plan UI, and voice tools for pause/resume of multi-step automations.

## Requirements

### Requirement: Persistent Plan task store
The app SHALL persist plan tasks locally (JSON under app files) as `StateFlow<List<PlanTask>>` with `id`, `title`, `details`/`instruction`, `status` (`PLANNED`, `IN_PROGRESS`, `PAUSED`, `COMPLETED`), optional `lastCompletedStep`/`scheduledNote`, and timestamps. Resume MUST reuse the same `id` without duplicates or `interrupted_by_new_task`/`superseded_by_ui_resume` leftovers; step context MUST live in `lastCompletedStep`, not nested «Уже сделано ранее» blocks in `details`.

#### Scenario: Pause persists last step
- **WHEN** an active automation is paused
- **THEN** a Plan task is stored with status `PAUSED`, the original instruction, and `lastCompletedStep` set to the human description of the last finished step

#### Scenario: Resume updates status without duplicate
- **WHEN** the user resumes a paused task from Plan UI or voice
- **THEN** that same task id becomes `IN_PROGRESS` (and `COMPLETED` on success) with no second task created for the same resume

#### Scenario: Resume does not nest prior-step text in details
- **WHEN** the user resumes the same paused task more than once
- **THEN** `details` stays free of stacked «Уже сделано ранее» paragraphs and prior progress is read from `lastCompletedStep`
### Requirement: Plan screen UI
The Plan root SHALL list only open tasks as compact ≤2-line rows; completed tasks go behind a «Выполненные · N» link. Add MUST be a bottom-end FAB. Row tap opens a full-screen editor. Delete MUST be an icon on every status with confirmation; deleting an active/paused run MUST cancel the agent turn and clear the overlay. Controls MUST use `MaterialTheme.colorScheme`, TalkBack descriptions, and ≥48.dp targets.

#### Scenario: Root list excludes completed cards
- **WHEN** the Plan root has both open and completed tasks
- **THEN** only open tasks appear as list rows and completed tasks are reachable only via the «Выполненные» link

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a task
- **THEN** a confirmation dialog is shown and the task is removed only after confirm

#### Scenario: Delete active run clears overlay
- **WHEN** the user confirms delete on an `IN_PROGRESS` or `PAUSED` task tied to the current run
- **THEN** the agent turn is cancelled, the overlay is detached, and the task is removed from the store

#### Scenario: Tap opens editor screen
- **WHEN** the user taps an open task row
- **THEN** a dedicated editor screen opens with Back, editable fields, and task actions (no modal dialog over the list)

#### Scenario: Delete button usable on paused card
- **WHEN** a PAUSED task shows Resume, Edit, and Delete
- **THEN** Delete remains at least 48.dp tall/wide enough to activate and is not compressed to a vertical sliver

#### Scenario: Optional play stop stays compact
- **WHEN** optional Play/Stop icons appear beside delete on an open task row
- **THEN** the row stays within two text lines and touch targets remain ≥48.dp

### Requirement: Plan voice tools
`ToolRegistry` SHALL expose: `list_plan_tasks` (SAFE), `add_plan_task` (SAFE), `edit_plan_task` (SAFE), `delete_plan_task` (SENSITIVE — confirmation required), `pause_current_task` (SAFE), `get_last_action` (SAFE), `resume_plan_task` (SAFE). The system prompt MUST describe these tools and how to answer pause / last-step / resume / plan CRUD requests. Tool results MUST be honest (no claiming delete/add without a successful store write).

#### Scenario: Delete is sensitive
- **WHEN** the model calls `delete_plan_task`
- **THEN** ConfirmationGuard awaits voice/button confirmation before deleting

#### Scenario: List returns paused and future tasks
- **WHEN** the model calls `list_plan_tasks`
- **THEN** the tool output includes future and paused tasks with last completed step when present

### Requirement: Persist Plan on start and interrupt
When a user task begins (Chat, Voice Interaction, or Test), the system SHALL immediately persist a Plan task as `IN_PROGRESS` with the instruction text. On any interruption — user/auto pause, agent error/exception, coroutine cancellation, or explicit session cancel — the active run MUST be persisted as `PAUSED` with `lastCompletedStep` when known and a clear human description, so the task remains visible on the Plan tab for resume. Completing successfully MAY mark the same task `COMPLETED`.

#### Scenario: Start writes Plan immediately
- **WHEN** the user starts a new automation instruction
- **THEN** diagnostics include an `ActionStep` RUNNING line and Plan contains an `IN_PROGRESS` task for that instruction before tools finish

#### Scenario: Error or cancel leaves a paused Plan task
- **WHEN** the agent turn fails, is cancelled, or the session cancels while a run is active
- **THEN** Plan stores a `PAUSED` task with the original instruction and last completed step when available

#### Scenario: New task is not blocked by a stale pause
- **WHEN** the tracker is left `PAUSED` from a prior run and the user issues a new instruction
- **THEN** the new instruction starts a fresh run (after persisting the prior pause if needed) instead of being silently ignored

### Requirement: No false auto-pause from system UI
Auto-pause MUST ignore `com.android.systemui`, other system packages, and Vox's own package, and MUST ignore non-interaction window/content change events.

#### Scenario: Systemui window change does not pause
- **WHEN** accessibility reports activity from `com.android.systemui` during a RUNNING task
- **THEN** execution is not auto-paused solely for that package

### Requirement: Plan completed page
The app SHALL provide a Completed Plan page with Back, listing `COMPLETED` tasks in the same compact ≤2-line row format with delete icon and tap-to-edit. System Back and the toolbar Back MUST return to the Plan root.

#### Scenario: Completed page lists only done tasks
- **WHEN** the user opens «Выполненные»
- **THEN** only `COMPLETED` tasks are shown in compact rows

### Requirement: Plan task editor page
Creating or editing a Plan task SHALL use a full-screen page (Back + title) with title/details/(optional) note fields, Save, Delete-with-confirmation, and Resume/Stop when applicable. FAB «Добавить задачу» MUST open this page in create mode. Back MUST return to the previous Plan list (root or Completed).

#### Scenario: FAB creates via editor page
- **WHEN** the user activates the Plan add FAB
- **THEN** the task editor opens empty for create and saving adds a `PLANNED` task

### Requirement: Plan voice tools resume reuse
`resume_plan_task` SHALL mark the resolved task `IN_PROGRESS` and continue that `planTaskId` without inserting a new Plan row for the resume itself.

#### Scenario: Voice resume reuses id
- **WHEN** the model calls `resume_plan_task` for a paused task
- **THEN** the repository still contains a single row for that id in `IN_PROGRESS`
