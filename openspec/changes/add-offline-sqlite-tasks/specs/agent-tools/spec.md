## ADDED Requirements

### Requirement: Native offline Vox task tools
When Tasks default is Vox (or the user targets built-in tasks), the agent SHALL use `vox_tasks_create|list|update|delete|projects|share` against local SQLite without UI automation or MCP.

#### Scenario: Create task offline by voice
- **WHEN** the user says to add a task and Tasks default is Vox
- **THEN** the agent calls `vox_tasks_create` and the task appears in the local store

#### Scenario: Delete requires spoken confirmation
- **WHEN** the model calls `vox_tasks_delete`
- **THEN** ConfirmationGuard awaits user confirmation before executing the delete

#### Scenario: Project delete requires confirmation
- **WHEN** the model calls `vox_tasks_projects` with `action=delete`
- **THEN** ConfirmationGuard awaits confirmation before deleting the project

#### Scenario: Prompts prefer vox_tasks when default is Vox
- **WHEN** system prompts are built and Tasks default is Vox
- **THEN** RU and EN prompts instruct the model to use `vox_tasks_*` offline instead of opening an external task app for ordinary task CRUD

#### Scenario: Share opens send sheet without fake delivery
- **WHEN** `vox_tasks_share` formats and shares task text
- **THEN** the tool opens messenger/mail/`ACTION_SEND` and MUST NOT claim the message was delivered
