# quick-add-ui Specification

## Purpose

Shared `VoxQuickAddSheet` above the IME for fast create flows on Tasks, Memory Facts, and Plan — Vox forest theme, autofocus, TalkBack RU/EN.

## Requirements

### Requirement: Shared VoxQuickAddSheet
The app SHALL provide reusable Compose `VoxQuickAddSheet`: Todoist-inspired bar above the IME (`imePadding()`), Vox `MaterialTheme.colorScheme` only (never Todoist blue), elevated rounded card, drag handle, autofocus borderless primary field, horizontal action chips, primary rounded-square submit, TalkBack RU+EN. IME Done/Send MUST submit when the trimmed primary text is non-blank.

#### Scenario: Opens above keyboard with autofocus
- **WHEN** a host screen opens the Quick-Add sheet
- **THEN** the sheet is elevated above the IME, the primary field is focused, and the keyboard does not cover the sheet chrome

#### Scenario: Submit requires non-blank title
- **WHEN** the user activates submit or IME Done with only whitespace in the primary field
- **THEN** no item is created and the sheet stays open

#### Scenario: Chips stay on Vox palette
- **WHEN** action chips are shown
- **THEN** their colors use `colorScheme` surface/container tones and not a hardcoded blue brand color

### Requirement: Quick-Add hosts on Tasks, Memory, and Plan
`VoxQuickAddSheet` SHALL create items on Tasks (title; description/project/date chips), Memory Facts (fact text; optional category chip), and Plan (title; optional details/note chips) via existing stores without schema changes.

#### Scenario: Tasks FAB opens Quick-Add
- **WHEN** the user activates the Tasks add FAB
- **THEN** `VoxQuickAddSheet` opens (not a full-screen create route) and a successful submit creates a `VoxTask`

#### Scenario: Memory FAB opens Quick-Add
- **WHEN** the user activates the Memory Facts add FAB
- **THEN** `VoxQuickAddSheet` opens and a successful submit creates a `MemoryFact`

#### Scenario: Plan FAB opens Quick-Add
- **WHEN** the user activates the Plan add FAB
- **THEN** `VoxQuickAddSheet` opens and a successful submit creates a `PlanTask` with status `PLANNED`
