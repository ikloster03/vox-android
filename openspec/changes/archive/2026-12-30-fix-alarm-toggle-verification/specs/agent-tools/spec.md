## ADDED Requirements

### Requirement: Alarm List Goal Verification Before Success
For alarm goals (set/enable/disable/cancel HH:MM), before claiming COMPLETED the
system MUST verify the Clock Alarm list shows the target row with the expected
`checked` state, opening and scrolling the list when needed. On failure it MUST
either fix once via `set_toggle` or report an honest partial. Spoken success MUST
come from verified state.

#### Scenario: Exists and ON passes
- **WHEN** the goal is enable/set `13:30` and the list shows that row `checked=true`
- **THEN** verification passes and success speech may claim the alarm is on

#### Scenario: Exists but OFF fails honestly
- **WHEN** the goal is enable/set `13:30` and the list shows that row `checked=false`
- **THEN** verification fails, COMPLETED MUST NOT be claimed as full success, and
  speech states the alarm exists but is off (or a single `set_toggle` retry is
  attempted first)

#### Scenario: Missing row fails
- **WHEN** no row containing `13:30` is found after bounded scroll
- **THEN** verification fails with an honest missing-alarm message

### Requirement: Cancel Alarm Means Switch Off
«Отмени будильник» / «отмени этот будильник» SHALL mean turn the alarm switch
OFF. It MUST NOT delete the alarm. Deleting anything continues to require the
sensitive confirmation gate. «Этот будильник» SHOULD resolve to the alarm set by
the previous task when no explicit time is given.

#### Scenario: Cancel previous 14:32
- **WHEN** the prior task set `14:32` and the user says «отмени этот будильник»
- **THEN** the agent targets the `14:32` row with desired `checked=false` and
  does not open a delete confirmation unless the user asked to delete

### Requirement: Reuse Existing One-Off Alarm
When `set_alarm` runs while the Clock alarm list shows an identical one-off
alarm, the tool SHALL enable that alarm with the idempotent toggle instead of
creating a duplicate.

#### Scenario: Duplicate 13:30 avoided
- **WHEN** `set_alarm` is called for 13:30 and a one-off 13:30 row is visible
- **THEN** that row is switched on and no new alarm intent is launched

### Requirement: Clock Alarm Tool Guidance
Agent tool hints and system prompts (RU and EN) SHALL instruct: enable an
existing matching one-off via `set_toggle`; create via FAB / `set_alarm` only
when absent; never blindly click Switch; never claim success without list
verification.

#### Scenario: Existing 13:30 one-off
- **WHEN** the list already has a one-off `13:30` alarm that is OFF
- **THEN** guidance prefers `set_toggle checked=true` on that row over creating a
  duplicate via FAB / `set_alarm`

## MODIFIED Requirements

### Requirement: Prompt Requires Row Match For List Toggles
The agent system prompt (RU and EN) SHALL instruct the model that before tapping
a list switch/button it MUST match `"row"` and vertical bounds `top..bottom`,
prefer `set_toggle` / `ensure_checked` with desired `checked` for Switch /
SlidingButton / CompoundButton, and after the action MUST verify the intended
row state (e.g. alarm `16:30` Off/Выключено). Blind click toggles on checkable
nodes are discouraged.

#### Scenario: Prompt mentions row verification
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions the `row` field (and bounds) for list controls and post-tap
  verification (including `set_toggle` / `verified`)

#### Scenario: Prompt prefers idempotent set_toggle
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it prefers `set_toggle` / `ensure_checked` over blind Switch clicks
