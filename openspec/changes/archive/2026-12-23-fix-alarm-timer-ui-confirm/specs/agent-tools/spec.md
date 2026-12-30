## ADDED Requirements

### Requirement: set_alarm And set_timer Wait For Clock UI Before Claiming Success
After launching `AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER`, the tool MUST NOT return an immediate “saved / set” success. When Accessibility is active, the tool SHALL wait briefly (about 1.8–2.0s) for the clock app window to appear or stabilize (via `ScreenSnapshotWaiter` or equivalent non-main-thread polling), then inspect the current screen snapshot before returning.

#### Scenario: HyperOS opens New alarm confirmation
- **WHEN** `set_alarm` runs and `com.android.deskclock` shows «Новый будильник» / “New alarm” with a confirm control (✓ / Save / OK / Done / …)
- **THEN** the tool result status is `UI_CONFIRMATION_REQUIRED`, includes the current screen snapshot, and explicitly states the alarm is NOT saved yet and the confirm control must be pressed, then verified via `read_screen`

#### Scenario: Silent SKIP_UI with no clock UI
- **WHEN** `set_alarm` / `set_timer` runs with `EXTRA_SKIP_UI` and the foreground package does not switch to a clock app
- **THEN** the tool reports that the system request was sent without opening clock UI (not a verified “saved” claim) and does not invent a list confirmation

#### Scenario: Clock list or running timer visible
- **WHEN** after the intent the clock app shows the alarms list or an already-running timer UI
- **THEN** the tool returns the current snapshot and instructs the agent to verify the requested time is present and enabled (or the timer is running) before telling the user it succeeded

### Requirement: Prompt Forbids Claiming Alarm Or Timer Saved Without Verification
The system prompt (RU and EN) SHALL require that after `set_alarm` / `set_timer` the model never says the alarm/timer is set until save is confirmed. If a confirmation UI appears (e.g. HyperOS «Новый будильник»), the model MUST click the confirm control, then `read_screen` the alarms list and ensure the requested time is present and enabled. If confirmation or list verification fails, the model MUST honestly report where it stopped.

#### Scenario: Prompt mentions UI confirmation and list check
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions `UI_CONFIRMATION_REQUIRED` or equivalent confirmation/list verification rules for `set_alarm` / `set_timer` and forbids unverified “alarm set” / «будильник поставлен» claims
