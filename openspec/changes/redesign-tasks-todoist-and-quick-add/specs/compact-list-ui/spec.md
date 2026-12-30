## MODIFIED Requirements

### Requirement: Shared FAB above floating pill
Screens that add items beside the floating pill SHALL use a primary «+» FAB bottom-end, 12–16.dp above the pill, with TalkBack add description and list bottom clearance. On Tasks, Memory Facts, and Plan the FAB MUST open `VoxQuickAddSheet` instead of navigating straight to a full-screen create page.

#### Scenario: FAB clears the pill
- **WHEN** the user is on Plan or Memory with the floating pill visible
- **THEN** the add FAB is bottom-end, above the pill with a visible gap, and does not overlap pill tabs

#### Scenario: Tasks FAB opens Quick-Add
- **WHEN** the user activates the Tasks add FAB
- **THEN** Quick-Add opens above the keyboard without leaving the Tasks tab

## ADDED Requirements

### Requirement: Tasks card row chrome
Tasks list items MAY use a card-style compact row on `MaterialTheme.colorScheme` with a circular checkbox, title (max two lines), optional subtitle, and merged TalkBack description. Touch targets MUST stay ≥48.dp. Destructive delete MUST require confirmation.

#### Scenario: Card row stays compact
- **WHEN** a task has a long title and metadata
- **THEN** the row shows at most two text lines with ellipsis and does not expand for full details
