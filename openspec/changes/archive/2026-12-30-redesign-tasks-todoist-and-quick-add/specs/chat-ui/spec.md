## MODIFIED Requirements

### Requirement: Dedicated Memory screen
The Memory root SHALL list saved facts as compact ≤2-line rows with trailing delete (≥48.dp, TalkBack, confirm). Add MUST be a bottom-end FAB that opens `VoxQuickAddSheet` for create. Tapping a fact MUST open a full-screen editor. Empty state MUST stay clear; layout MUST clear the floating pill; colors MUST use `MaterialTheme.colorScheme` only.

#### Scenario: Empty memory is understandable
- **WHEN** there are no saved facts
- **THEN** the Memory screen shows an empty-state message and still offers add via FAB

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact from the list icon or editor
- **THEN** a confirmation dialog is required before the fact is removed

#### Scenario: Tap opens memory editor
- **WHEN** the user taps a memory fact row
- **THEN** a dedicated editor screen opens (not a dialog) with the fact text editable

#### Scenario: FAB opens Quick-Add create
- **WHEN** the user activates the Memory Facts add FAB
- **THEN** `VoxQuickAddSheet` opens and a successful submit creates a fact without navigating to the full-screen create editor

### Requirement: Memory fact editor page
Editing a memory fact SHALL use a full-screen page with Back, text field, category, Save, and Delete-with-confirmation. Creating from the FAB MUST use `VoxQuickAddSheet`. The store MUST support updating an existing fact by id. Back MUST return to the Memory root.

#### Scenario: Edit persists fact text
- **WHEN** the user changes a fact on the editor page and saves
- **THEN** the Memory list shows the updated text for the same fact id

#### Scenario: Quick-Add create persists fact
- **WHEN** the user submits a non-blank fact in Quick-Add with an optional category
- **THEN** `ChatMemoryStore` stores the fact and the Facts list shows it

### Requirement: Memory Facts and Actions subsections
The Memory root SHALL show «Факты» | «Действия» segmented control on `MaterialTheme.colorScheme`, ≥48.dp, TalkBack `Role.Tab` + `selected`. Facts rows ≤2 lines with delete-with-confirmation and FAB add via Quick-Add. Actions rows ≤2 lines with delete-with-confirmation, no add FAB. Nested editors MUST hide the floating pill.

#### Scenario: Empty memory facts is understandable
- **WHEN** there are no saved facts and the Facts tab is selected
- **THEN** the Memory screen shows an empty-state message and still offers add via FAB

#### Scenario: Empty actions is understandable without FAB
- **WHEN** there are no action recipes and the Actions tab is selected
- **THEN** the Memory screen shows an empty-state message and does not show an add FAB

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact from the list icon or editor
- **THEN** a confirmation dialog is required before the fact is removed

#### Scenario: Tap opens memory editor
- **WHEN** the user taps a memory fact row
- **THEN** a dedicated editor screen opens with editable text and category

#### Scenario: Segmented control is accessible
- **WHEN** TalkBack focuses the Facts or Actions segment
- **THEN** the control exposes `Role.Tab`, a clear label, and `selected` matching the active subsection
