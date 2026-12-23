## ADDED Requirements

### Requirement: Container And Toggle Class Row Context
`read_screen` SHALL attach `"row"` for checkable toggles (including MIUI `SlidingButton`), toggle widget classes, and duplicated clickable labels. Prefer list-item container labels over Y-band neighbors; keep `checked` on checkable nodes; omit `"row"` on unique non-generic controls.

#### Scenario: MIUI SlidingButton alarm rows
- **WHEN** HyperOS Clock shows two alarm rows with identical «Будильник»/«Включено» toggles next to `12:00` and `16:30`
- **THEN** each toggle has a distinct `"row"` with its own time and includes `checked`

#### Scenario: Container grouping preferred over Y-band
- **WHEN** toggles sit in distinct `RecyclerView` item containers
- **THEN** `"row"` comes from labels inside the same item container

### Requirement: Click By Node Id Is Bounds-Strict
`ui_action` click-by-`node` MUST rematch the snapshot target by bounds/`row`, never the first same-label peer. Missing id MUST error and ask for `read_screen` again. Diagnostics MUST log `"row"` when present.

#### Scenario: Duplicate labels keep the intended row
- **WHEN** the agent clicks the `16:30` toggle id while `12:00` shares the same label
- **THEN** the live click targets `16:30`, not the first DFS/`findFirstByText` hit

#### Scenario: Stale node id fails closed
- **WHEN** the requested distilled id is absent from the current snapshot
- **THEN** `ui_action` errors without clicking a same-label peer
