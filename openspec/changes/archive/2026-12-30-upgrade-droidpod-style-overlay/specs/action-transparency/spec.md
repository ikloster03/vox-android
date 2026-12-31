## MODIFIED Requirements

### Requirement: Visual action feedback
While an action run is `RUNNING` the overlay SHALL show an animated emerald edge glow on the physical rounded display perimeter, an optional rounded emerald target highlight, and a bottom-center status pill with the step label or localized default («Vox управляет» / «Vox is controlling»). Chrome MUST use the Vox emerald palette (never Telegram blue). On `PAUSED`, failure, completion, cancel, or Plan delete the overlay MUST detach immediately with zero fade-out.

#### Scenario: Running chrome while active
- **WHEN** execution is RUNNING
- **THEN** the animated emerald perimeter and bottom status pill are attached and visible

#### Scenario: Overlay detaches on pause
- **WHEN** execution transitions to PAUSED
- **THEN** the overlay is fully removed (`removeView` / detach) immediately with no fade-out animation

#### Scenario: Default controlling label when step label missing
- **WHEN** a run is RUNNING without a specific step label
- **THEN** the pill shows the localized default «Vox управляет» (RU) or «Vox is controlling» (EN)

#### Scenario: Pill dodges target bounds
- **WHEN** the active target bounds overlap the bottom pill resting area
- **THEN** the pill lifts or moves under the status-bar inset so it does not cover the tapped control

### Requirement: TalkBack-invisible and OEM-visible accessibility overlay
The system SHALL attach a non-interactive `TYPE_ACCESSIBILITY_OVERLAY` from `VoxAccessibilityService` with the five non-touch/non-focus layout flags, translucent format, title `VoxActionHighlight`, and `windowAnimations = 0`. API 30+ MUST use cutout mode `ALWAYS` and `fitInsetsTypes = 0` (API 28–29: `SHORT_EDGES`). The root View MUST stay TalkBack-invisible. Attach MUST use the AccessibilityService context.

#### Scenario: Overlay does not steal TalkBack focus
- **WHEN** the overlay is visible during an automation step
- **THEN** TalkBack continues exploring the underlying app and does not land on the overlay

#### Scenario: Overlay cleaned up on service stop
- **WHEN** the accessibility service unbinds or is destroyed
- **THEN** the overlay window is removed and no leaked View remains

#### Scenario: Overlay visible on OEM Android 16
- **WHEN** an action run is RUNNING on a device that grants accessibility overlays
- **THEN** the perimeter glow and status pill are visible above the underlying app including cutout regions

#### Scenario: Instant hide ignores system window animations
- **WHEN** `hideHighlightImmediate` runs after pause/cancel
- **THEN** `windowAnimations` is 0 and the View is detached without a system exit animation

### Requirement: Overlay excluded from screen distillation
`AccessibilityWindowPicker` and screen distillation MUST ignore windows belonging to `ru.vox.assistant`, including the accessibility overlay titled `VoxActionHighlight`.

#### Scenario: Distill prefers underlying app
- **WHEN** the highlight overlay is attached and Telegram is underneath
- **THEN** distilled screen content describes Telegram, not the overlay

## ADDED Requirements

### Requirement: Animated perimeter edge glow
The overlay SHALL render a dp-scaled edge glow (core ~2.75dp, halo ~18–22dp) along true display corner radii, with a 15% clockwise shimmer every 3200 ms and an action-energy lift. API 33+ SHOULD use AGSL `RuntimeShader`; otherwise a stroke/`PathMeasure` fallback MUST run. Animation callbacks MUST stop on detach/hide.

#### Scenario: Shimmer completes a full lap in 3200ms
- **WHEN** the overlay is visible without pause
- **THEN** the bright segment advances at constant arc-length speed completing one perimeter lap every 3200 ms

#### Scenario: No frames while hidden
- **WHEN** the overlay is detached or suppressed
- **THEN** no animation invalidate callbacks continue to schedule frames
