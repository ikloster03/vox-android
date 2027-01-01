## MODIFIED Requirements

### Requirement: Persistent Plan task store
The app SHALL persist plan tasks locally (JSON under app files) as `StateFlow<List<PlanTask>>` with `id`, `title`, `details`/`instruction`, `status` (`PLANNED`, `IN_PROGRESS`, `PAUSED`, `COMPLETED`, `CANCELLED`), optional `lastCompletedStep`/`scheduledNote`, and timestamps. Resume MUST reuse the same `id` without duplicates or `interrupted_by_new_task`/`superseded_by_ui_resume` leftovers; step context MUST live in `lastCompletedStep`, not nested «Уже сделано ранее» blocks in `details`.

#### Scenario: Pause persists last step
- **WHEN** an active automation is paused
- **THEN** a Plan task is stored with status `PAUSED`, the original instruction, and `lastCompletedStep` set to the human description of the last finished step

#### Scenario: Resume updates status without duplicate
- **WHEN** the user resumes a paused task from Plan UI or voice
- **THEN** that same task id becomes `IN_PROGRESS` (and `COMPLETED` on success) with no second task created for the same resume

#### Scenario: Resume does not nest prior-step text in details
- **WHEN** the user resumes the same paused task more than once
- **THEN** `details` stays free of stacked «Уже сделано ранее» paragraphs and prior progress is read from `lastCompletedStep`

#### Scenario: Cancelled status is persisted
- **WHEN** a Plan task is marked `CANCELLED` after an explicit overlay stop
- **THEN** the store retains `CANCELLED` across process restarts and the task is not treated as open/resumable

## ADDED Requirements

### Requirement: Explicit overlay stop marks Plan CANCELLED
When the user stops an active automation via the overlay Stop button, the system SHALL persist the related Plan task as `CANCELLED` (not `IN_PROGRESS`). `CANCELLED` tasks MUST NOT appear as open/resumable rows; they MAY appear with completed/closed tasks under a cancelled status label. Auto-pause and voice pause remain `PAUSED` and resumable — only explicit overlay Stop (and equivalent full-cancel paths that opt into cancel) use `CANCELLED`.

#### Scenario: Overlay stop writes CANCELLED
- **WHEN** the overlay Stop button cancels a RUNNING run tied to a Plan task
- **THEN** that task's status becomes `CANCELLED` and it is no longer listed among open Plan tasks

#### Scenario: Auto-pause still uses PAUSED
- **WHEN** the user taps the underlying app (user intervention) during RUNNING
- **THEN** the Plan task remains `PAUSED` (not `CANCELLED`) so resume still works
