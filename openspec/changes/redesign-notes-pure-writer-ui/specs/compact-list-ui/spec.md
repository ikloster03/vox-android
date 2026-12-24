## ADDED Requirements

### Requirement: Notes Pure Writer chrome instead of list FAB
The Notes **root** surface SHALL NOT use the compact list + `VoxAbovePillFab` as the primary chrome; it SHALL use the Pure Writer editor with a circular `+` control above the floating pill. The Notes **drawer** note rows and **notebooks** sheet rows SHALL reuse compact Vox list patterns (≥48.dp touch targets, ≤2-line previews where applicable, delete via IconButton or menu with confirmation) and forest-green `MaterialTheme.colorScheme` styling.

#### Scenario: Root Notes is editor not list FAB
- **WHEN** the user opens the Notes root tab
- **THEN** they see the Pure Writer editor with a circular new-note control rather than a full-screen compact notes list as the primary surface

#### Scenario: Drawer rows stay compact and accessible
- **WHEN** the notes drawer lists notes
- **THEN** each row stays compact (title + preview/metadata), touch targets are at least 48.dp, and delete requires confirmation
