## ADDED Requirements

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
