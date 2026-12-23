## ADDED Requirements

### Requirement: TalkBack-invisible accessibility overlay
The system SHALL attach a non-interactive action overlay with `TYPE_ACCESSIBILITY_OVERLAY` from `VoxAccessibilityService` using non-touchable, non-focusable window flags. The root View MUST hide itself and descendants from TalkBack and MUST be removed on service unbind/destroy and after action completion or cancel.

#### Scenario: Overlay does not steal TalkBack focus
- **WHEN** the overlay is visible during an automation step
- **THEN** TalkBack continues exploring the underlying app and does not land on the overlay

#### Scenario: Overlay cleaned up on service stop
- **WHEN** the accessibility service unbinds or is destroyed
- **THEN** the overlay window is removed and no leaked View remains

### Requirement: Visual action feedback
While an action runs the overlay SHALL show a glowing screen perimeter, a rounded highlight for the target element bounds when applicable, and a compact top status chip with a short Russian step label. Running chrome uses Telegram blue `#4EA4F6`; paused chrome uses amber/orange.

#### Scenario: Running vs paused chrome
- **WHEN** execution is RUNNING
- **THEN** the perimeter uses the active blue accent
- **WHEN** execution is PAUSED
- **THEN** the perimeter uses amber/orange and the chip says «На паузе»

### Requirement: Overlay excluded from screen distillation
`AccessibilityWindowPicker` and screen distillation MUST ignore windows belonging to `ru.vox.assistant`, including the accessibility overlay.

#### Scenario: Distill prefers underlying app
- **WHEN** the highlight overlay is attached and Telegram is underneath
- **THEN** distilled screen content describes Telegram, not the overlay

### Requirement: Unified step tracking
Significant automation steps SHALL pass through a shared tracker that updates the overlay, speaks a short human Russian phrase, and logs detailed diagnostics under tags `ActionStep`, `ActionOverlay`, and `Plan`.

#### Scenario: Speech omits technical noise
- **WHEN** a click step runs on a node with bounds and package
- **THEN** spoken text MUST NOT contain `pkg=`, node ids, or raw coordinates

#### Scenario: Diagnostic log keeps detail
- **WHEN** the same step runs
- **THEN** the diagnostic buffer records package, bounds, result, and duration under `ActionStep`

### Requirement: Own-action window and auto-pause
Before Vox performs click, setText, gesture, global action, or openApp, the service SHALL mark a short own-action window. Explicit user interaction outside that window during RUNNING execution SHALL pause, persist a PAUSED Plan task with `lastCompletedStep`, and speak a short pause notice.

#### Scenario: Vox click does not auto-pause
- **WHEN** Vox clicks inside a marked own-action window
- **THEN** execution continues without pausing

#### Scenario: User tap pauses
- **WHEN** the user taps while a task is RUNNING and no own-action window is active
- **THEN** execution pauses and a PAUSED Plan task is stored

### Requirement: Voice pause, last step, and resume
The assistant SHALL support voice pause, last-step inquiry, and resume of the latest or named PAUSED Plan task with awareness of `lastCompletedStep`.

#### Scenario: Ask last step
- **WHEN** the user asks what was done last
- **THEN** the assistant answers from the last completed step journal and task status
