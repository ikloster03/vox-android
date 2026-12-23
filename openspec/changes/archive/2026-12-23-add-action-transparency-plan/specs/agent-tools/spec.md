## ADDED Requirements

### Requirement: Plan and execution-control tools
The agent tool registry SHALL include plan and execution-control tools: `list_plan_tasks`, `add_plan_task`, `edit_plan_task`, `delete_plan_task`, `pause_current_task`, `get_last_action`, and `resume_plan_task`, with sensitivities SAFE except `delete_plan_task` which is SENSITIVE.

#### Scenario: Safe plan mutations without confirm
- **WHEN** the model calls `add_plan_task` or `edit_plan_task` or `pause_current_task` or `resume_plan_task` or `get_last_action` or `list_plan_tasks`
- **THEN** the tool executes without ConfirmationGuard confirmation

#### Scenario: Sensitive plan delete
- **WHEN** the model calls `delete_plan_task`
- **THEN** execution waits for explicit confirmation before deleting

### Requirement: System prompt covers Plan and pause/resume
The default system prompt SHALL instruct the model to use the new tools for «добавь в план», «что в плане», «измени/удали задачу», «пауза», «что делалось последнее?», and «продолжи», and SHALL remind that deletions require the sensitive tool (not a plain-text confirm question with empty tools).

#### Scenario: Pause request uses tool
- **WHEN** the user says «поставь на паузу»
- **THEN** the model is expected to call `pause_current_task` (or equivalent control path) rather than only narrating a pause
