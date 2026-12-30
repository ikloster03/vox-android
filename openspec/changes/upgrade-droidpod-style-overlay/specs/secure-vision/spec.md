## ADDED Requirements

### Requirement: Suppress action overlay during vision screenshots
Before `SecureScreenshotCapturer` / `AccessibilityService.takeScreenshot` runs for `analyze_screen_vision`, the system SHALL temporarily suppress or hide the action highlight overlay (perimeter glow and status pill) so they do not appear in the captured image. After capture completes, the overlay SHALL be restored only when an action run is still `RUNNING`; otherwise it SHALL remain hidden.

#### Scenario: Glow absent from vision JPEG
- **WHEN** `analyze_screen_vision` captures a screenshot while the action overlay is attached
- **THEN** the overlay is suppressed before `takeScreenshot` and the in-memory JPEG does not include the glow or pill chrome

#### Scenario: Restore only while still running
- **WHEN** capture finishes and the action run is still RUNNING
- **THEN** the overlay becomes visible again

#### Scenario: Stay hidden after pause during capture
- **WHEN** capture finishes but the run is no longer RUNNING (paused/completed/failed/idle)
- **THEN** the overlay remains detached/hidden
