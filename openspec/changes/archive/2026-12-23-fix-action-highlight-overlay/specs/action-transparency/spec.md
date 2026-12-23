## ADDED Requirements

### Requirement: Accessibility-service window token for overlay
The action highlight overlay MUST obtain `WindowManager` and inflate its root `View` from the connected `AccessibilityService` context. Using `applicationContext` for `TYPE_ACCESSIBILITY_OVERLAY` attach is forbidden.

#### Scenario: Attach uses service WindowManager
- **WHEN** the accessibility service shows the action overlay
- **THEN** `addView` is performed with a `WindowManager` from the service context (not the application context)

#### Scenario: Invalid context is rejected and logged
- **WHEN** overlay code would attach with an application context
- **THEN** attach is skipped or fails closed and `VoxDebugLog` records an `ActionOverlay` error/skip entry

### Requirement: Overlay events in Vox diagnostics buffer
Every overlay lifecycle outcome — attach, show, update, hide, detach, error, and skip — MUST be written to the same `VoxDebugLog` ring buffer exported by «Vox diagnostics».

#### Scenario: Skip when service inactive appears in diagnostics
- **WHEN** the tracker requests a visible overlay but `VoxAccessibilityService` is not connected
- **THEN** diagnostics contain an `ActionOverlay` skip line

#### Scenario: Attach failure appears in diagnostics
- **WHEN** `WindowManager.addView` throws
- **THEN** diagnostics contain an `ActionOverlay` error line with the failure reason

### Requirement: Manual overlay probe on Test screen
The Test screen SHALL provide a control that shows the action highlight overlay briefly without an LLM turn, so users can verify visibility and TalkBack non-interference on device.

#### Scenario: Probe shows perimeter and status chip
- **WHEN** the user activates «Проверить подсветку» while accessibility is on
- **THEN** the overlay appears with perimeter chrome and a status label, then hides, and diagnostics record the probe under `ActionOverlay`

### Requirement: Test-screen commands use the action tracker
Text and voice commands run from the Test screen MUST start and finish the shared `ActionExecutionTracker` the same way Chat and the digital assistant do, including `ActionStep` diagnostic lines.

#### Scenario: Test-screen tool run logs ActionStep
- **WHEN** the user runs a command from the Test screen that executes tools
- **THEN** diagnostics include `ActionStep` state transitions for that run

### Requirement: Target bounds reported for semantic clicks
When Vox performs a semantic click (or gesture tap fallback) during an active run, the tracker MUST receive the target screen bounds so the overlay can highlight the element.

#### Scenario: Click updates overlay target rect
- **WHEN** a `ui_action` click succeeds (or falls back to gesture) while a run is RUNNING
- **THEN** the overlay target highlight uses the clicked element's bounds and diagnostics record those bounds under `ActionStep`

### Requirement: TalkBack-invisible and OEM-visible accessibility overlay
The system SHALL attach a non-interactive `TYPE_ACCESSIBILITY_OVERLAY` from `VoxAccessibilityService` with non-touchable, non-focusable flags, hide it from TalkBack, tear it down on service stop, and keep it visually prominent while a run is active.

#### Scenario: Overlay does not steal TalkBack focus
- **WHEN** the overlay is visible during an automation step
- **THEN** TalkBack continues exploring the underlying app and does not land on the overlay

#### Scenario: Overlay cleaned up on service stop
- **WHEN** the accessibility service unbinds or is destroyed
- **THEN** the overlay window is removed and no leaked View remains

#### Scenario: Overlay visible on OEM Android 16
- **WHEN** an action run is RUNNING on a device that grants accessibility overlays
- **THEN** the perimeter and status chip are visible above the underlying app
