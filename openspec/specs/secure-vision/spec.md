# secure-vision Specification

## Purpose

Secure vision fallback: gated screenshots, redaction, and analyze_screen vision tool policy.

## Requirements

### Requirement: RAM-Only Screenshot Capture
The system SHALL capture screenshots only via `AccessibilityService.takeScreenshot`, convert to software `ARGB_8888`, downscale longest side to ≤1024px, JPEG-compress in memory (~70–75%), Base64-encode, and ALWAYS close/recycle buffers in `finally`. Image bytes and Base64 SHALL NEVER be persisted or logged.

#### Scenario: Capture produces in-memory JPEG metadata only
- **WHEN** a permitted vision capture succeeds
- **THEN** JPEG/Base64 exist only in RAM for the vision LLM call, buffers are closed/recycled, and logs contain dimensions/size/elapsed — never image bytes or Base64

### Requirement: Vision Opt-In Default Off
Vision fallback SHALL be disabled by default (`visionFallbackEnabled = false`). When disabled, `analyze_screen_vision` SHALL refuse with a localized Settings hint and SHALL NOT call `takeScreenshot`.

#### Scenario: Disabled toggle refuses before capture
- **WHEN** vision fallback is OFF and the agent calls `analyze_screen_vision`
- **THEN** the tool returns a structured localized refusal and no screenshot is taken

### Requirement: Sensitive UI And Package Blocking
Before `takeScreenshot`, `VisionSecurityGuard` SHALL block on password nodes / sensitive autofill hints, denylisted banking/payment/password-manager/2FA packages, and keyguard / lockscreen / biometric / SystemUI secure windows.

#### Scenario: Password field blocks capture
- **WHEN** any visible node is a password field or has a sensitive autofill hint
- **THEN** capture is refused with a structured sensitive-UI error and no screenshot is taken

#### Scenario: Banking package blocks capture
- **WHEN** the foreground package is a denylisted banking/payment/password-manager/2FA app
- **THEN** capture is refused with a structured sensitive-package error and no screenshot is taken

### Requirement: FLAG_SECURE And Screenshot Errors Map Cleanly
OS screenshot failures including `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW` SHALL map to localized structured errors (e.g. `blocked_secure_window`) and SHALL NOT crash the service or agent turn.

#### Scenario: Secure window maps to blocked_secure_window
- **WHEN** `takeScreenshot` fails with `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW`
- **THEN** the tool returns a localized structured `blocked_secure_window` error without crashing

### Requirement: Per-Turn Vision Cap
The system SHALL allow at most 3 `analyze_screen_vision` calls per agent turn. Further calls SHALL be refused with a structured cap error without taking another screenshot.

#### Scenario: Fourth vision call in a turn is refused
- **WHEN** vision has already been invoked 3 times in the current turn
- **THEN** the fourth call is refused for exceeding the per-turn cap and no screenshot is taken

### Requirement: Multimodal Vision LLM Client
`core-llm` SHALL support OpenAI-compatible multimodal chat completions with `text` + `image_url` data-URL (`detail: low`). HTTP 400/422 from text-only models SHALL yield a localized “configure a vision-capable model in Settings” message.

#### Scenario: Text-only model error is localized
- **WHEN** the vision request returns HTTP 400 or 422 indicating multimodal content is unsupported
- **THEN** the failure message tells the user to set a vision-capable model in Settings

### Requirement: Vision Settings Persistence
Settings SHALL expose a Vision fallback section: toggle default OFF with RAM-only/security explanation; optional vision endpoint, model, and encrypted API key. Blank optional fields SHALL fall back to the main LLM config.

#### Scenario: Blank vision fields use main LLM config
- **WHEN** vision is enabled and vision endpoint/model/key fields are blank
- **THEN** the vision client uses the main LLM base URL, model, and API key

#### Scenario: Vision API key is encrypted at rest
- **WHEN** the user saves a Vision API key
- **THEN** it is stored via the same encrypted preferences mechanism as the main LLM API key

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
