## ADDED Requirements

### Requirement: Plan voice tools resume reuse
`resume_plan_task` SHALL mark the resolved task `IN_PROGRESS` and continue that `planTaskId` without inserting a new Plan row for the resume itself.

#### Scenario: Voice resume reuses id
- **WHEN** the model calls `resume_plan_task` for a paused task
- **THEN** the repository still contains a single row for that id in `IN_PROGRESS`

## MODIFIED Requirements

### Requirement: Persistent Plan task store
The app SHALL persist plan tasks locally (JSON under app files) exposing `StateFlow<List<PlanTask>>`. Each `PlanTask` MUST include `id`, `title`, `details`/`instruction`, `status` (`PLANNED`, `IN_PROGRESS`, `PAUSED`, `COMPLETED`), optional `lastCompletedStep`, optional `scheduledNote`, `createdAt`, and `updatedAt`. Resume of an existing task MUST reuse the same `id` (status → `IN_PROGRESS`, success → `COMPLETED`) and MUST NOT create a duplicate row or leave the same task `PAUSED` with `interrupted_by_new_task` / `superseded_by_ui_resume`. Step context for resume MUST live in `lastCompletedStep`; `details` MUST NOT accumulate repeated «Уже сделано ранее: …» blocks.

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
The Plan root screen SHALL list paused/active tasks first (showing «На паузе», «Последний шаг: …», and a Resume action), then future/planned tasks (and optionally completed). It SHALL provide Add task (title, details/instruction, optional note), Edit, Delete with a mandatory confirmation dialog, and Resume. Action buttons MUST never clip: primary Resume/Stop on its own row when present, Edit and Delete on a second row (or equivalent wrapping layout) with ≥48.dp touch targets. Delete MUST be available for `PLANNED`, `PAUSED`, `IN_PROGRESS`, and `COMPLETED`; deleting an active/paused run MUST cancel the in-flight agent turn and clear the action overlay. All interactive controls MUST have clear TalkBack `contentDescription`.

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a task
- **THEN** a confirmation dialog is shown and the task is removed only after confirm

#### Scenario: Delete button usable on paused card
- **WHEN** a PAUSED task shows Resume, Edit, and Delete
- **THEN** Delete remains at least 48.dp tall/wide enough to activate and is not compressed to a vertical sliver

#### Scenario: Delete active run clears overlay
- **WHEN** the user confirms delete on an `IN_PROGRESS` or `PAUSED` task tied to the current run
- **THEN** the agent turn is cancelled, the overlay is detached, and the task is removed from the store
