## ADDED Requirements

### Requirement: Overlay and a11y cost while idle in Vox chat
When there is no RUNNING automation, or accessibility events originate from `ru.vox.assistant`, the service MUST avoid expensive per-keystroke tree walks so typing in Chat stays smooth. Overlay hide/clear MUST stop pending hide callbacks and detach the View.

#### Scenario: Typing in Vox chat after pause
- **WHEN** the user types in the Vox Chat composer after a task was paused
- **THEN** no action-highlight overlay View remains attached and own-package text events do not trigger heavy distillation

## MODIFIED Requirements

### Requirement: Own-action window and auto-pause
Before Vox performs click, setText, gesture, global action, or openApp, the service SHALL mark a short own-action window. Explicit user interaction outside that window during RUNNING execution SHALL pause, persist a PAUSED Plan task with `lastCompletedStep`, and speak a short pause notice. Auto-pause MUST treat as user intervention only: touch interaction start, view click, and view text changed. `TYPE_VIEW_SCROLLED` and automatic window/content changes from the launched app MUST NOT auto-pause.

#### Scenario: Vox click does not auto-pause
- **WHEN** Vox clicks inside a marked own-action window
- **THEN** execution continues without pausing

#### Scenario: User tap pauses
- **WHEN** the user taps while a task is RUNNING and no own-action window is active
- **THEN** execution pauses and a PAUSED Plan task is stored

#### Scenario: App scroll after Vox open does not auto-pause
- **WHEN** Telegram (or another target app) emits `TYPE_VIEW_SCROLLED` shortly after Vox completes an automation step and no own-action window is required for that event
- **THEN** execution MUST NOT auto-pause solely because of that scroll event

### Requirement: Visual action feedback
While an action run is `RUNNING` the overlay SHALL show a glowing screen perimeter, a rounded highlight for the target element bounds when applicable, and a compact top status chip with a short Russian step label (running chrome Telegram blue `#4EA4F6`). When the run becomes `PAUSED`, fails, completes, is cancelled, or the related Plan task is deleted, the overlay MUST immediately hide and detach from `WindowManager` (no lingering «На паузе» chrome).

#### Scenario: Running chrome while active
- **WHEN** execution is RUNNING
- **THEN** the perimeter uses the active blue accent and the overlay View is attached

#### Scenario: Overlay detaches on pause
- **WHEN** execution transitions to PAUSED
- **THEN** the overlay is fully removed (`removeView` / detach) and is not left visible with a paused label

#### Scenario: Running vs paused chrome
- **WHEN** execution is RUNNING
- **THEN** the perimeter uses the active blue accent
- **WHEN** execution is PAUSED
- **THEN** the perimeter uses amber/orange and the chip says «На паузе»
