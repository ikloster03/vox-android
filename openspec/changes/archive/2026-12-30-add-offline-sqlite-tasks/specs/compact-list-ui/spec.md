## ADDED Requirements

### Requirement: Tasks list uses compact Vox list chrome
The Tasks tab SHALL reuse compact list patterns (≤2-line rows, ≥48.dp touch targets, `VoxAbovePillFab` clearance above the floating pill, delete via IconButton + confirmation) and forest-green `MaterialTheme.colorScheme` styling consistent with Plan/Memory.

#### Scenario: FAB clears the bottom pill
- **WHEN** the Tasks list shows the add FAB
- **THEN** the FAB sits above the floating navigation pill with the shared clearance gap
