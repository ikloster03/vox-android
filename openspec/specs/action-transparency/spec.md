# action-transparency Specification

## Purpose

Non-interactive a11y action overlay, step speech, and auto-pause coordination for TalkBack coexistence.

## Requirements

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

### Requirement: TalkBack-invisible accessibility overlay
The system SHALL attach a non-interactive action overlay with `TYPE_ACCESSIBILITY_OVERLAY` from `VoxAccessibilityService` using non-touchable, non-focusable window flags. The root View MUST hide itself and descendants from TalkBack and MUST be removed on service unbind/destroy and after action completion or cancel.

#### Scenario: Overlay does not steal TalkBack focus
- **WHEN** the overlay is visible during an automation step
- **THEN** TalkBack continues exploring the underlying app and does not land on the overlay

#### Scenario: Overlay cleaned up on service stop
- **WHEN** the accessibility service unbinds or is destroyed
- **THEN** the overlay window is removed and no leaked View remains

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

### Requirement: Overlay excluded from screen distillation
`AccessibilityWindowPicker` and screen distillation MUST ignore windows belonging to `ru.vox.assistant`, including the accessibility overlay titled `VoxActionHighlight`.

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

### Requirement: Voice pause, last step, and resume
The assistant SHALL support voice pause, last-step inquiry, and resume of the latest or named PAUSED Plan task with awareness of `lastCompletedStep`.

#### Scenario: Ask last step
- **WHEN** the user asks what was done last
- **THEN** the assistant answers from the last completed step journal and task status

### Requirement: Reliable step narration TTS
Significant automation steps SHALL speak a short human Russian phrase on Voice Interaction, Chat, and Test entry paths. Spoken text MUST omit tool ids and screen-node dumps. Step utterances MUST use non-flush queueing, MUST NOT restart STT on completion, and MUST retry briefly if TTS is still initializing instead of dropping the phrase. Speak / skip / error outcomes MUST appear in diagnostics under `ActionStep` and/or `TTS`.

#### Scenario: Step speech is attempted for tool steps
- **WHEN** a user task runs tools such as `open_app` or `ui_action` from Chat, Voice, or Test
- **THEN** the step narrator receives a human Russian phrase for that tool and diagnostics record the TTS speak or skip reason

#### Scenario: Step TTS does not restart listening
- **WHEN** a step utterance completes while an agent run is still busy
- **THEN** auto-listen / STT MUST NOT start from that step utterance id

#### Scenario: Speech omits technical noise
- **WHEN** a click step runs on a node with bounds and package
- **THEN** spoken text MUST NOT contain `pkg=`, node ids, or raw coordinates

### Requirement: Human-Readable open_app And ui_action Step Speech
Step TTS for `open_app` and `ui_action` SHALL use resolved human names before speech (app display name; node text/description). Raw `packageName` and numeric «элемент N» ids are forbidden. Missing labels use «Нажимаю кнопку».

#### Scenario: open_app speaks display name
- **WHEN** `open_app` runs for `com.android.deskclock` with launcher label «Часы»
- **THEN** the spoken step is «Открываю Часы» (or equivalent without the package name)

#### Scenario: ui_action click speaks node label
- **WHEN** `ui_action` click targets a distilled node labeled «Таймер»
- **THEN** the spoken step contains «Таймер» and does not contain «элемент 36» or the raw node id

### Requirement: Overlay and a11y cost while idle in Vox chat
When there is no RUNNING automation, or accessibility events originate from `ru.vox.assistant`, the service MUST avoid expensive per-keystroke tree walks so typing in Chat stays smooth. Overlay hide/clear MUST stop pending hide callbacks and detach the View.

#### Scenario: Typing in Vox chat after pause
- **WHEN** the user types in the Vox Chat composer after a task was paused
- **THEN** no action-highlight overlay View remains attached and own-package text events do not trigger heavy distillation

### Requirement: Animated perimeter edge glow
The overlay SHALL render a dp-scaled edge glow (core ~2.75dp, halo ~18–22dp) along true display corner radii, with a 15% clockwise shimmer every 3200 ms and an action-energy lift. API 33+ SHOULD use AGSL `RuntimeShader`; otherwise a stroke/`PathMeasure` fallback MUST run. Animation callbacks MUST stop on detach/hide.

#### Scenario: Shimmer completes a full lap in 3200ms
- **WHEN** the overlay is visible without pause
- **THEN** the bright segment advances at constant arc-length speed completing one perimeter lap every 3200 ms

#### Scenario: No frames while hidden
- **WHEN** the overlay is detached or suppressed
- **THEN** no animation invalidate callbacks continue to schedule frames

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

### Requirement: Overlay geometry never throws on empty coerce ranges
`ActionOverlayGeometry` pill / corner helpers and `HighlightView` initialization MUST tolerate pre-layout or tiny sizes (`width`/`height` ≤ 0, or `screenW - sideMargins < minPillWidth`). Calls that previously used `coerceIn(min, max)` with `max < min` (e.g. `maximum -155.0` vs `minimum 26.0` on HyperOS density) MUST use a safe range (`safeMax = maxOf(min, max)` or an early default layout) and MUST NOT throw `IllegalArgumentException`.

#### Scenario: Pre-layout HighlightView constructs
- **WHEN** `HighlightView` is constructed before the overlay window has a real size (or with `width=0` / `height=0`)
- **THEN** construction completes without throwing and attach may proceed

#### Scenario: Small or inverted pill width range
- **WHEN** `layoutPill` receives `screenW` so small that the computed max width is below the min edge
- **THEN** it returns a finite safe `PillLayout` without throwing

### Requirement: RUNNING run shows perimeter and status pill
When Accessibility is connected and a run enters `RUNNING`, the action overlay MUST attach and show the emerald perimeter glow plus the bottom status pill (e.g. «Выполняю…»). A geometry failure MUST be fixed at the source — wrapping create in `runCatching` alone is not sufficient product behavior.

#### Scenario: First RUNNING step shows chrome
- **WHEN** diagnostics would previously log `HighlightView create failed: IllegalArgumentException: Cannot coerce value to an empty range` and `show skipped — view not attached`
- **THEN** after the fix, attach succeeds and the overlay is visible for the RUNNING state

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

### Requirement: Toggle Step Labels Prefer Row Time
Action transparency step TTS and overlay labels for toggle / `set_toggle` steps
SHALL prefer a single phrase that includes the alarm row time (and enable/disable
intent) rather than generic control text («Включено», «Отключено», «Будильник»).

#### Scenario: Enable 13:30 label
- **WHEN** the agent runs `set_toggle` with desired ON on row `13:30`
- **THEN** the step label contains `13:30` and enable wording, identical for TTS
  and overlay
