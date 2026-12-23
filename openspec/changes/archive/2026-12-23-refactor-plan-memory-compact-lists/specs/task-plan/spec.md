## MODIFIED Requirements

### Requirement: Plan screen UI
The Plan root screen SHALL list only open tasks (`IN_PROGRESS`, `PAUSED`, `PLANNED`) as compact ≤2-line rows (title; status label plus optional last-step fragment). Completed tasks MUST NOT fill the root list; instead a compact «Выполненные · N» link opens a dedicated Completed page. Add MUST be a bottom-end FAB (not a full-width top button). Tapping a task row MUST open a full-screen task editor (not a dialog). Delete MUST be an icon on every status (`PLANNED`, `PAUSED`, `IN_PROGRESS`, `COMPLETED`) with a mandatory confirmation dialog; deleting an active/paused run MUST cancel the in-flight agent turn and clear the action overlay. Optional compact Play/Stop icons MAY appear beside delete without growing the row above two text lines. All interactive controls MUST use `MaterialTheme.colorScheme`, clear TalkBack `contentDescription`, and ≥48.dp touch targets.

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

## ADDED Requirements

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
