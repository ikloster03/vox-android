## MODIFIED Requirements

### Requirement: Plan screen UI
The Plan root SHALL list only open tasks as compact ≤2-line rows; completed tasks go behind a «Выполненные · N» link. Add MUST be a bottom-end FAB that opens `VoxQuickAddSheet` for create. Row tap opens a full-screen editor. Delete MUST be an icon on every status with confirmation; deleting an active/paused run MUST cancel the agent turn and clear the overlay. Controls MUST use `MaterialTheme.colorScheme`, TalkBack descriptions, and ≥48.dp targets.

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

#### Scenario: FAB opens Quick-Add create
- **WHEN** the user activates the Plan add FAB
- **THEN** `VoxQuickAddSheet` opens for create and a successful submit adds a `PLANNED` task without navigating to the full-screen create editor

#### Scenario: Delete button usable on paused card
- **WHEN** a PAUSED task shows Resume, Edit, and Delete
- **THEN** Delete remains at least 48.dp tall/wide enough to activate and is not compressed to a vertical sliver

#### Scenario: Optional play stop stays compact
- **WHEN** optional Play/Stop icons appear beside delete on an open task row
- **THEN** the row stays within two text lines and touch targets remain ≥48.dp

### Requirement: Plan task editor page
Editing an existing Plan task SHALL use a full-screen page (Back + title) with title/details/(optional) note fields, Save, Delete-with-confirmation, and Resume/Stop when applicable. Creating from the FAB MUST use `VoxQuickAddSheet` (full-screen create route MAY remain for deep links). Back from the editor MUST return to the previous Plan list (root or Completed).

#### Scenario: FAB creates via editor page
- **WHEN** the user activates the Plan add FAB
- **THEN** Quick-Add opens for create and submitting a non-blank title adds a `PLANNED` task

#### Scenario: Edit still uses editor page
- **WHEN** the user opens an existing plan task from the list
- **THEN** the full-screen editor page opens with editable fields
