# accessibility-snapshot Specification

## Purpose

Accessibility tree snapshot helpers for durable node identity, list toggles, and row disambiguation.

## Requirements

### Requirement: Row Context For Ambiguous List Controls
`read_screen` / `ScreenDistiller` JSON SHALL include an optional compact `"row"` string on ambiguous list controls (checkable widgets and clickable peers with empty, generic, or duplicated labels). `"row"` MUST come from neighboring nodes in the same horizontal band, exclude the control’s own text/desc, and stay within ~80–100 characters. Unique non-generic text controls MUST omit `"row"`.

#### Scenario: Alarm list switches share On/Off labels
- **WHEN** the clock alarms list shows switches labeled «Включено» next to distinct times `11:30` and `16:30`
- **THEN** each switch node in the distilled JSON has a distinct `"row"` containing its row’s time/label text (e.g. `11:30` vs `16:30`) and not the generic On/Off label alone

#### Scenario: Unique labeled button has no row
- **WHEN** a clickable button has a unique non-generic label (e.g. «Отправить») and no duplicate peers
- **THEN** the distilled node omits `"row"`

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
