## ADDED Requirements

### Requirement: Idempotent Toggle Set Via ui_action
`ui_action` SHALL accept actions `set_toggle` and `ensure_checked` with a desired
boolean `checked`. The tool MUST resolve the row switch, read checked state before
acting, click only when current ≠ desired, re-read after settle, and return
`before`, `after`, `desired`, `verified`, and `clicked`.

#### Scenario: Already ON — no click
- **WHEN** `set_toggle` targets the `13:30` alarm switch with `checked=true` and
  the live node is already checked
- **THEN** no click is performed, `clicked=false`, `verified=true`, and
  `before=after=true`

#### Scenario: OFF then enable verified
- **WHEN** `set_toggle` targets `13:30` with `checked=true` and the switch is OFF
- **THEN** exactly one click runs, post-settle `after=true`, and `verified=true`

#### Scenario: Click does not change state
- **WHEN** a click is attempted but post-settle `after` still differs from desired
- **THEN** `verified=false` and the tool result MUST NOT claim success

### Requirement: Toggle Anti-Flap Guard
Within a single user task, if the same toggle row identity has been flipped ≥2
times, further flip attempts MUST be blocked, diagnostics MUST log
`toggle flap blocked`, and the tool MUST force a re-read / verification instead
of oscillating.

#### Scenario: Third flip blocked
- **WHEN** the `13:30` switch was flipped twice already in the current task and
  another toggle click/`set_toggle` would flip it again
- **THEN** the action is refused with `toggle flap blocked` and no additional click

### Requirement: Click Occlusion And Bottom Chrome Refusal
`ui_action` click / `set_toggle` MUST NOT tap a switch that is invisible or
covered by a FAB, navigation bar, later sibling, or higher window. The tool MAY
scroll the row into view once before refusing. `set_toggle` MUST NOT resolve to
a navigation tab.

#### Scenario: FAB overlapping row switch
- **WHEN** a FAB overlaps the bottom alarm row’s switch bounds
- **THEN** the switch is scrolled into view or refused, and the FAB is not tapped

#### Scenario: Bottom tab is not an alarm toggle
- **WHEN** `set_toggle` is given a navigation tab, or a switch sits under the tab bar
- **THEN** the click is refused and the tool asks for `read_screen` again

#### Scenario: Intentional tab click
- **WHEN** the model clicks the «Таймер» tab directly
- **THEN** the tab click is allowed

### Requirement: Consistent Human Label For Toggle Steps
TTS step speech and the action overlay highlight label for a toggle/set_toggle
MUST use the same human phrase, preferring the row time over generic
On/Off/Будильник/Отключено.

#### Scenario: Overlay matches spoken
- **WHEN** `set_toggle` enables the `13:30` row
- **THEN** both TTS and overlay use the same phrase containing `13:30`

## MODIFIED Requirements

### Requirement: Container And Toggle Class Row Context
`read_screen` SHALL attach `"row"` for checkable toggles (including MIUI
`SlidingButton`), toggle widget classes, and duplicated clickable labels. Prefer
list-item container labels over Y-band neighbors; keep `checked` on checkable
nodes and on toggle-class nodes when `isChecked` or On/Off `stateDescription` is
available; omit `"row"` on unique non-generic controls.

#### Scenario: MIUI SlidingButton alarm rows
- **WHEN** HyperOS Clock shows two alarm rows with identical «Будильник»/«Включено»
  toggles next to `12:00` and `16:30`
- **THEN** each toggle has a distinct `"row"` with its own time and includes `checked`

#### Scenario: Container grouping preferred over Y-band
- **WHEN** toggles sit in distinct `RecyclerView` item containers
- **THEN** `"row"` comes from labels inside the same item container

#### Scenario: Xiaomi Clock list exposes checked per row
- **WHEN** the Alarm tab lists `12:00` ON and `13:30` OFF
- **THEN** distilled JSON includes `checked:true` for `12:00` and `checked:false`
  for `13:30`
