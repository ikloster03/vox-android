## ADDED Requirements

### Requirement: Action overlay must never crash the process
`ActionHighlightOverlay` attach, draw, and window operations MUST be fail-closed. Shader/GPU/OEM failures SHALL log to diagnostics and fall back to Canvas strokes (or skip drawing) without killing the process. Unsafe AGSL MUST NOT be the production edge renderer.

#### Scenario: Shader or draw failure falls back
- **WHEN** AGSL compilation, uniform update, or hardware draw fails (or AGSL is disabled)
- **THEN** the overlay continues with Canvas stroke rendering (or hides safely), logs an `ActionOverlay` warning/error, and the app process stays alive

#### Scenario: First RUNNING step with live Accessibility service
- **WHEN** `VoxAccessibilityService` is connected and a run enters `RUNNING`
- **THEN** showing the highlight overlay does not crash the process; on failure the tracker may continue without visible chrome after an `ActionOverlay` error/skip log

#### Scenario: Invalid addView is caught
- **WHEN** `WindowManager.addView` throws `BadTokenException` / `IllegalArgumentException` on API 36
- **THEN** the exception is caught, logged under `ActionOverlay`, and the agent turn is not killed by an uncaught overlay error
