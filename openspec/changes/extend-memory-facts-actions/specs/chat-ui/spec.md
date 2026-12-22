## ADDED Requirements

### Requirement: Memory Facts and Actions subsections
The Memory root SHALL show a compact segmented control «Факты» | «Действия» using `MaterialTheme.colorScheme`, touch targets ≥48.dp, and TalkBack `Role.Tab` + `selected`. Facts rows SHALL be ≤2 lines (text; category · source) with delete-with-confirmation and FAB add. Actions rows SHALL be ≤2 lines (title; app · steps · enabled) with delete-with-confirmation, no add FAB, and a clear empty state. Nested fact/recipe editors MUST hide the floating pill.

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

### Requirement: Memory fact editor page
Creating or editing a memory fact SHALL use a full-screen page with Back, text field, category selection, Save, and Delete-with-confirmation (edit mode). The store MUST support updating an existing fact by id including category and `updatedAt`.

#### Scenario: Edit persists fact text and category
- **WHEN** the user changes a fact’s text or category on the editor page and saves
- **THEN** the Memory Facts list shows the updated text and category meta for the same fact id

### Requirement: Action recipe detail page
Tapping an action recipe SHALL open a full-screen detail page (pill hidden) with rename, an «Авто-прогон» switch bound to `enabled`, a human-readable step list, and delete-with-confirmation. The switch MUST persist via `ActionMemoryStore.setEnabled`; auto-run execution is out of scope.

#### Scenario: Toggle auto-run persists
- **WHEN** the user toggles «Авто-прогон» on a recipe detail page
- **THEN** `ActionMemoryStore` persists the new `enabled` value and the Actions list subtitle reflects it
