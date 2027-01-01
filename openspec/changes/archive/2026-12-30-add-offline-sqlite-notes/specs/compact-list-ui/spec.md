## ADDED Requirements

### Requirement: Notes list uses compact Vox list chrome
The Notes tab SHALL reuse compact list patterns (≤2-line rows, ≥48.dp touch targets, `VoxAbovePillFab` clearance above the floating pill, delete via IconButton + confirmation, share via IconButton) and forest-green `MaterialTheme.colorScheme` styling consistent with Tasks/Plan/Memory.

#### Scenario: FAB clears the bottom pill
- **WHEN** the Notes list shows the add FAB
- **THEN** the FAB sits above the floating navigation pill with the shared clearance gap
