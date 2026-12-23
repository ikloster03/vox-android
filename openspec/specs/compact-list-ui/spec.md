# compact-list-ui Specification

## Purpose

Shared compact list chrome for Plan and Memory: ≤2-line rows, FAB, and dedicated editor pages.

## Requirements

### Requirement: Shared compact list row
Plan and Memory list items SHALL use a shared compact row composable on `MaterialTheme.colorScheme` only. Each row MUST show at most two text lines (title and subtitle), each with `maxLines = 1` and ellipsis. Trailing destructive delete MUST be an `IconButton` (≥48.dp touch target) with TalkBack `contentDescription` that names the item. The row body MUST be a single clickable control with `Role.Button` and a merged content description.

#### Scenario: Row stays two lines
- **WHEN** a Plan or Memory item has a long title and long subtitle
- **THEN** the list row shows exactly one truncated title line and one truncated subtitle line without expanding for full details

#### Scenario: Delete is icon-only with confirmation path
- **WHEN** the user activates the trailing delete icon on a list row
- **THEN** TalkBack announces a delete description that includes the item name, the touch target is at least 48.dp, and a confirmation dialog is required before removal

### Requirement: Shared FAB above floating pill
Screens that add items from a root tab with the floating bottom pill SHALL place a primary-colored `FloatingActionButton` with a «+» icon in the bottom-end corner. The FAB MUST sit about 12–16.dp above the top of the pill (plus any screen-local padding already clearing the pill), expose TalkBack `contentDescription` for add, and the list MUST keep bottom content padding so the FAB does not cover the last rows.

#### Scenario: FAB clears the pill
- **WHEN** the user is on Plan or Memory with the floating pill visible
- **THEN** the add FAB is bottom-end, above the pill with a visible gap, and does not overlap pill tabs

### Requirement: Compact navigation link row
A compact link row (e.g. «Выполненные · N») SHALL match settings-style rows: ≥48.dp height, title + optional count, trailing chevron, `Role.Button`, and TalkBack description that includes the destination name and count.

#### Scenario: Completed link announces count
- **WHEN** there are completed Plan tasks
- **THEN** the «Выполненные» link shows the count and TalkBack includes that count
