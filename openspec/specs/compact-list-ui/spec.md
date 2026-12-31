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
Screens that add items beside the floating pill SHALL use a primary «+» FAB bottom-end, 12–16.dp above the pill, with TalkBack add description and list bottom clearance. On Tasks, Memory Facts, and Plan the FAB MUST open `VoxQuickAddSheet` instead of navigating straight to a full-screen create page.

#### Scenario: FAB clears the pill
- **WHEN** the user is on Plan or Memory with the floating pill visible
- **THEN** the add FAB is bottom-end, above the pill with a visible gap, and does not overlap pill tabs

#### Scenario: Tasks FAB opens Quick-Add
- **WHEN** the user activates the Tasks add FAB
- **THEN** Quick-Add opens above the keyboard without leaving the Tasks tab

### Requirement: Compact navigation link row
A compact link row (e.g. «Выполненные · N») SHALL match settings-style rows: ≥48.dp height, title + optional count, trailing chevron, `Role.Button`, and TalkBack description that includes the destination name and count.

#### Scenario: Completed link announces count
- **WHEN** there are completed Plan tasks
- **THEN** the «Выполненные» link shows the count and TalkBack includes that count

### Requirement: Tasks list uses compact Vox list chrome
The Tasks tab SHALL reuse compact list patterns (≤2-line rows, ≥48.dp touch targets, `VoxAbovePillFab` clearance above the floating pill, delete via IconButton + confirmation) and forest-green `MaterialTheme.colorScheme` styling consistent with Plan/Memory.

#### Scenario: FAB clears the bottom pill
- **WHEN** the Tasks list shows the add FAB
- **THEN** the FAB sits above the floating navigation pill with the shared clearance gap

### Requirement: Notes list uses compact Vox list chrome
The Notes tab SHALL reuse compact list patterns (≤2-line rows, ≥48.dp touch targets, `VoxAbovePillFab` clearance above the floating pill, delete via IconButton + confirmation, share via IconButton) and forest-green `MaterialTheme.colorScheme` styling consistent with Tasks/Plan/Memory.

#### Scenario: FAB clears the bottom pill
- **WHEN** the Notes list shows the add FAB
- **THEN** the FAB sits above the floating navigation pill with the shared clearance gap

### Requirement: Notes Pure Writer chrome instead of list FAB
The Notes **root** surface SHALL NOT use the compact list + `VoxAbovePillFab` as the primary chrome; it SHALL use the Pure Writer editor with a circular `+` control above the floating pill. The Notes **drawer** note rows and **notebooks** sheet rows SHALL reuse compact Vox list patterns (≥48.dp touch targets, ≤2-line previews where applicable, delete via IconButton or menu with confirmation) and forest-green `MaterialTheme.colorScheme` styling.

#### Scenario: Root Notes is editor not list FAB
- **WHEN** the user opens the Notes root tab
- **THEN** they see the Pure Writer editor with a circular new-note control rather than a full-screen compact notes list as the primary surface

#### Scenario: Drawer rows stay compact and accessible
- **WHEN** the notes drawer lists notes
- **THEN** each row stays compact (title + preview/metadata), touch targets are at least 48.dp, and delete requires confirmation

### Requirement: Tasks card row chrome
Tasks list items MAY use a card-style compact row on `MaterialTheme.colorScheme` with a circular checkbox, title (max two lines), optional subtitle, and merged TalkBack description. Touch targets MUST stay ≥48.dp. Destructive delete MUST require confirmation.

#### Scenario: Card row stays compact
- **WHEN** a task has a long title and metadata
- **THEN** the row shows at most two text lines with ellipsis and does not expand for full details

### Requirement: Self-Check progress uses compact rows
The Self-Check progress list SHALL use compact ≤2-line rows on `MaterialTheme.colorScheme` only: check name + status/duration on line 1, concise note on line 2 (ellipsis). Rows MUST expose TalkBack `contentDescription` with name, status, and note without reading full log dumps. Touch targets for Run/Stop/Share SHALL be ≥48.dp.

#### Scenario: Long note truncates
- **WHEN** a check note exceeds one line
- **THEN** the row still shows at most two text lines with ellipsis and does not expand for the full dump

### Requirement: Self-Check preflight banner stays compact
The default-apps preflight banner on Self-Check SHALL use existing Settings chrome (`MaterialTheme.colorScheme`, compact ≤2-line primary text where applicable, TalkBack touch target ≥ 48.dp) and MUST NOT introduce a card-heavy dashboard layout.

#### Scenario: Banner fits settings chrome
- **WHEN** the preflight banner is visible
- **THEN** it shows a short warning, category slug summary, and one configure action without multi-stat strips

### Requirement: TinyASR Models rows stay compact
TinyASR STT rows on the Models screen SHALL follow compact ≤2-line list row conventions (title + one supporting line / status), Vox dark forest-green theme, and TalkBack-friendly content descriptions without expanding into multi-card dashboards.

#### Scenario: Compact TinyASR download row
- **WHEN** the Models STT group shows TinyASR
- **THEN** the row stays within the compact list pattern (≤2 lines of primary text) with download/select/delete actions
