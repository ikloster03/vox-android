## MODIFIED Requirements

### Requirement: Dedicated Memory screen
The Memory root screen SHALL list saved facts as compact ≤2-line rows (primary text; secondary category/date/substring), each with a trailing delete `IconButton` (≥48.dp, TalkBack description including the fact) that requires confirmation. Add MUST be a bottom-end FAB opening a full-screen create page — not an inline top form card. Tapping a fact row MUST open a full-screen editor with Back, editable text, Save, and Delete-with-confirmation. Empty state MUST remain understandable and still offer add via FAB. Layout MUST clear the floating pill; TalkBack MUST cover fact text and destructive intent. Colors MUST use `MaterialTheme.colorScheme` only.

#### Scenario: Empty memory is understandable
- **WHEN** there are no saved facts
- **THEN** the Memory screen shows an empty-state message and still offers add via FAB

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact from the list icon or editor
- **THEN** a confirmation dialog is required before the fact is removed

#### Scenario: Tap opens memory editor
- **WHEN** the user taps a memory fact row
- **THEN** a dedicated editor screen opens (not a dialog) with the fact text editable

## ADDED Requirements

### Requirement: Memory fact editor page
Creating or editing a memory fact SHALL use a full-screen page with Back, a text field, Save, and Delete-with-confirmation (edit mode). The store MUST support updating an existing fact by id. Back MUST return to the Memory root.

#### Scenario: Edit persists fact text
- **WHEN** the user changes a fact on the editor page and saves
- **THEN** the Memory list shows the updated text for the same fact id
