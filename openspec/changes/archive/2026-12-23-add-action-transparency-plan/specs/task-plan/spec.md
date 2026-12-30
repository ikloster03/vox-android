## ADDED Requirements

### Requirement: Persistent Plan task store
The app SHALL persist plan tasks locally (JSON under app files) exposing `StateFlow<List<PlanTask>>`. Each `PlanTask` MUST include `id`, `title`, `details`/`instruction`, `status` (`PLANNED`, `IN_PROGRESS`, `PAUSED`, `COMPLETED`), optional `lastCompletedStep`, optional `scheduledNote`, `createdAt`, and `updatedAt`.

#### Scenario: Pause persists last step
- **WHEN** an active automation is paused
- **THEN** a Plan task is stored with status `PAUSED`, the original instruction, and `lastCompletedStep` set to the human description of the last finished step

#### Scenario: Resume updates status
- **WHEN** the user resumes a paused task
- **THEN** that task becomes `IN_PROGRESS` and execution continues with the saved instruction and last step context

### Requirement: Plan screen UI
The Plan root screen SHALL list paused/active tasks first (showing «На паузе», «Последний шаг: …», and a Resume action), then future/planned tasks (and optionally completed). It SHALL provide Add task (title, details/instruction, optional note), Edit, Delete with a mandatory confirmation dialog, and Resume. All interactive controls MUST have clear TalkBack `contentDescription` and ≥48dp touch targets.

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a task
- **THEN** a confirmation dialog is shown and the task is removed only after confirm

### Requirement: Plan voice tools
`ToolRegistry` SHALL expose: `list_plan_tasks` (SAFE), `add_plan_task` (SAFE), `edit_plan_task` (SAFE), `delete_plan_task` (SENSITIVE — confirmation required), `pause_current_task` (SAFE), `get_last_action` (SAFE), `resume_plan_task` (SAFE). The system prompt MUST describe these tools and how to answer pause / last-step / resume / plan CRUD requests. Tool results MUST be honest (no claiming delete/add without a successful store write).

#### Scenario: Delete is sensitive
- **WHEN** the model calls `delete_plan_task`
- **THEN** ConfirmationGuard awaits voice/button confirmation before deleting

#### Scenario: List returns paused and future tasks
- **WHEN** the model calls `list_plan_tasks`
- **THEN** the tool output includes future and paused tasks with last completed step when present
