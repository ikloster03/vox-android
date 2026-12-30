## ADDED Requirements

### Requirement: Semi-transparent Stop button with action overlay
While the action highlight overlay session is visible, the system SHALL attach a separate small touchable `TYPE_ACCESSIBILITY_OVERLAY` stop control from the AccessibilityService context. The button MUST be round, ≥56dp, ~60–70% alpha in the Vox forest-green palette, with a stop icon at bottom-end above system insets.

#### Scenario: Stop appears with RUNNING chrome
- **WHEN** an action run enters `RUNNING` and the highlight overlay attaches
- **THEN** the stop button overlay is also attached and visible

#### Scenario: Stop hides immediately on pause
- **WHEN** execution becomes `PAUSED`, `COMPLETED`, `FAILED`, or `CANCELLED`, or the highlight is hidden immediately
- **THEN** the stop button is removed with the highlight (no linger)

#### Scenario: WindowManager failure is non-fatal
- **WHEN** `addView` / `removeView` for the stop window throws
- **THEN** diagnostics record a stop/`ActionOverlay` error line and the agent turn continues without a process crash

### Requirement: Stop window stays touchable while screen stays touch-through
The highlight window MAY remain non-touchable. The stop window MUST receive taps; touches outside it MUST pass through to the underlying app. Show/hide MUST be idempotent, use clamped layout for tiny or zero sizes, and tear down on service unbind/destroy.

#### Scenario: Touches outside Stop pass through
- **WHEN** the stop overlay is visible and the user taps outside the button
- **THEN** the underlying app receives the touch and the stop window does not consume it

### Requirement: Overlay Stop cancels the agent completely
One activation of Stop SHALL cancel the agent/ReAct job and pending tool/gesture work, stop TTS, leave the mic off, hide highlight and stop chrome, mark the Plan task `CANCELLED`, log `agent stopped by user (overlay button)`, and speak «Остановлено». Stopping MUST NOT retry or start a follow-up LLM step; late results from the cancelled run MUST be dropped.

#### Scenario: Stop cancels without pause
- **WHEN** the user activates the overlay Stop button during a RUNNING agent turn
- **THEN** the tracker ends cancelled/idle, the Plan task is `CANCELLED`, the agent job is cancelled, overlay chrome is gone, and diagnostics contain `agent stopped by user (overlay button)`

#### Scenario: Stop does not auto-pause
- **WHEN** the user taps Stop on the Vox stop overlay
- **THEN** execution is cancelled explicitly and MUST NOT be persisted solely as a `PAUSED` takeover for resume

#### Scenario: App Explorer stop
- **WHEN** App Explorer is showing the highlight overlay and the user activates Stop
- **THEN** the explorer session stops and the overlay (including Stop) hides

### Requirement: Stop button TalkBack and exclusion from agent perception
The stop control MUST expose TalkBack content description «Остановить агента» and remain reachable with TalkBack. Vox overlay windows (`VoxActionHighlight`, `VoxActionStop`) and the own package MUST be excluded from `read_screen` and tap targets so the agent never reads or taps Stop.

#### Scenario: TalkBack can activate Stop
- **WHEN** TalkBack is on and the stop overlay is visible
- **THEN** the stop control is announced as «Остановить агента» and can be activated without focusing the non-interactive highlight chrome

#### Scenario: read_screen skips stop window
- **WHEN** the stop overlay is attached above Telegram (or another app)
- **THEN** distilled screen content describes the underlying app, not the stop or highlight overlay

#### Scenario: Agent tap targets skip Stop
- **WHEN** the agent resolves a click/gesture target while Stop is visible
- **THEN** the stop overlay window is not selected as a tap target
