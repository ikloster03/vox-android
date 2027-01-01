# app-explorer Specification

## Purpose

Read-only App Explorer mode that maps app UI structure for agent navigation without destructive actions.

## Requirements

### Requirement: Persistent App UI Map
The system SHALL persist an `AppUiMap` per explored package with `packageName` (unique key), `appLabel`, `appVersionCode`, `appVersionName`, `exploredAtMs`, honest `status` (`COMPLETED` | `BUDGET_REACHED` | `LOST_APP` | `NOTHING_TO_EXPLORE` | `FAILED`), optional detail/reason hint, `screens`, compact `promptSummary`, and metrics (`stepsTaken`, `settleAvgMs`, `recoveries`). Legacy stored `PARTIAL` SHALL load without crashing.

#### Scenario: Save and reload explored map
- **WHEN** exploration of an app completes successfully
- **THEN** the map is written to durable storage keyed by `packageName` and reloads with the same screens and `promptSummary`

#### Scenario: Re-run overwrites prior map
- **WHEN** the user re-runs exploration for the same package
- **THEN** the stored map is replaced (including version fields and screens)

#### Scenario: Honest status never fakes COMPLETED
- **WHEN** exploration ends with 0–1 steps and 0 recipes (splash, login wall, or a11y-empty UI)
- **THEN** status is `NOTHING_TO_EXPLORE` or `FAILED`, never `COMPLETED`

#### Scenario: Legacy PARTIAL loads safely
- **WHEN** a stored map has status string `PARTIAL`
- **THEN** the app does not crash and the map remains deletable / refreshable

### Requirement: Version Awareness And Invalidation
The system SHALL record `PackageInfo.longVersionCode` and `versionName` at exploration time. When the installed `longVersionCode` differs from `appVersionCode`, the map SHALL be treated as outdated: never injected into the agent prompt, surfaced in Settings as needing re-exploration («Приложение обновилось — нужно переисследовать»), and refreshable via a re-run action. Uninstalled packages SHALL NOT crash; the entry remains deletable.

#### Scenario: Updated app invalidates prompt injection
- **WHEN** the installed `versionCode` differs from the stored `appVersionCode`
- **THEN** the map is marked outdated and its `promptSummary` is not injected into the ReAct system prompt

#### Scenario: Matching version allows injection
- **WHEN** the installed `versionCode` equals the stored `appVersionCode` and status is usable
- **THEN** the compact `promptSummary` MAY be injected into the agent prompt for that package

### Requirement: Strictly Read-Only Exploration Guard
`ExplorerActionGuard` SHALL refuse editable, checkable, and password elements, denylisted sensitive packages (shared with Secure Vision), and mutating/destructive RU+EN keyword matches on text, contentDescription, or viewId. Safe navigation controls MAY be allowed.

#### Scenario: Mutating keyword is blocked
- **WHEN** an element label or view id contains a denylisted mutating keyword such as «отправить» or `delete`
- **THEN** the guard refuses the tap and exploration does not activate that element

#### Scenario: Checkable or editable is blocked
- **WHEN** an element is `isCheckable`, `isEditable`, or `isPassword`
- **THEN** the guard refuses the tap

#### Scenario: Sensitive package is refused
- **WHEN** the target package is on the banking/payment/password-manager/2FA/SystemUI denylist
- **THEN** exploration does not start for that package

#### Scenario: Safe navigation is allowed
- **WHEN** an element is a tab, menu, Back, or Settings-style navigation label without mutating keywords
- **THEN** the guard allows the tap

### Requirement: Bounded Cancellable Traversal
`AppExplorerEngine` SHALL explore with a configurable step budget (default ~30; Settings 30/60/100) and ~60 s time budget, stay inside `targetPackage`, and remain cancellable without TTS-reading all nodes. Launch wait, foreign/SystemUI refusal, Back/recovery/`LOST_APP`, settle, and empty-snapshot relaunch are defined by the scenarios below.

#### Scenario: External package bounce
- **WHEN** a tap navigates outside the target package
- **THEN** the engine recovers without acting on the foreign app, records the element as an external exit, and does not tap it again

#### Scenario: Wait for target before first tap
- **WHEN** exploration starts after launching `targetPackage`
- **THEN** no click or Back is issued until a foreground snapshot reports that package (or the wait times out without foreign-package taps)

#### Scenario: SystemUI and status-bar taps refused
- **WHEN** a candidate node belongs to `com.android.systemui`, an IME package, a launcher, or its bounds fall in the status/navigation bar
- **THEN** the guard/engine refuses the tap and no `dispatchGesture` fallback is used for that miss

#### Scenario: External package bounce without Back spam
- **WHEN** a tap leaves `targetPackage` and one Back does not restore it
- **THEN** the engine calls `openApp(targetPackage)` instead of looping `global_back`

#### Scenario: No Back on root screen
- **WHEN** navigation depth is 0 (root screen of the target app)
- **THEN** the engine does not call `global_back`

#### Scenario: Cancel stops promptly
- **WHEN** the user presses Stop during exploration
- **THEN** traversal stops without further taps and any transient overlay is hidden

#### Scenario: Empty first snapshot waits then relaunches
- **WHEN** the first snapshot after launch is empty or unstable within the wait window
- **THEN** the engine performs one clean relaunch and only then may fail with `empty_target_snapshot`

#### Scenario: Settle between steps
- **WHEN** the engine taps or presses Back during exploration
- **THEN** it waits for settle (min ~300 ms, max ~2.5 s) before the next snapshot and records `settleMs`

#### Scenario: Recovery Back then relaunch then LOST_APP
- **WHEN** a tap leaves `targetPackage` and Back×N does not restore it
- **THEN** the engine relaunches the target; if still lost after the recovery budget it stops with `LOST_APP`

#### Scenario: Step budget setting
- **WHEN** the user selects step budget 60 on the explorer screen and starts exploration
- **THEN** `ExplorerConfig.maxSteps` is 60 for that run (default remains 30)

### Requirement: Explorer Settings Surfaces
Settings SHALL expose «Исследователь приложений» with explored count and an outdated indicator when any map is stale. The list screen SHALL use compact ≤2-line rows (name + outdated; version/screens or update hint), per-row refresh and trash-with-confirm, row → detail (map, versions, re-run/delete), FAB → searchable launchable app picker (sensitive packages filtered or unavailable), and a live progress state with Stop.

#### Scenario: Delete requires confirmation
- **WHEN** the user taps the trash icon on an explored app
- **THEN** a confirmation dialog is shown before the map is deleted

#### Scenario: Picker blocks sensitive packages
- **WHEN** the app picker lists installed launchable apps
- **THEN** denylisted sensitive packages are unavailable for exploration

### Requirement: Explorer Overlay Lifecycle
While exploration runs, the system SHALL show Vox's non-interactive `ActionHighlightOverlay` with an exploring status label (and optional element highlight) without blocking clicks or fighting TalkBack. On pause, stop, cancel, finish, or error the overlay SHALL hide immediately via a `finally` path.

#### Scenario: Overlay on during explore
- **WHEN** exploration of an app starts successfully
- **THEN** the highlight overlay becomes visible with an exploring status label

#### Scenario: Overlay off on completion or stop
- **WHEN** exploration completes, is cancelled, or fails
- **THEN** the overlay is detached/hidden immediately even if an error occurs mid-run

### Requirement: Return To Explored Apps And Completion Report
After hiding the overlay, the system SHALL deep-link `MainActivity` to the Explored Apps list with `NEW_TASK | SINGLE_TOP | CLEAR_TOP` (including `onNewIntent`), show a clear completion banner, and speak one short TTS sentence summarizing the outcome without reading all screen nodes.

#### Scenario: Deep-link opens Explored Apps list
- **WHEN** exploration finishes (completed, partial, or stopped)
- **THEN** Vox is brought to the foreground on the Explored Apps list route even if another screen was showing

#### Scenario: Concise completion report
- **WHEN** exploration of «Часы» completes with N screens
- **THEN** the UI shows a completion message with N and TTS speaks one short sentence such as «Исследование приложения Часы завершено, найдено N экранов»

### Requirement: Batch Default-Apps Exploration Queue
The system SHALL offer «Исследовать все приложения по умолчанию» on App Explorer Settings. Before start, it SHALL confirm with the queued app list, count, and ETA from the per-app explorer time budget. The queue SHALL use unique packages from the default-apps store in category order, skipping Vox Tasks/Notes, unassigned, uninstalled, and non-launchable packages with a logged reason.

#### Scenario: Confirmation shows queue and ETA
- **WHEN** the user taps «Исследовать все приложения по умолчанию» and at least one eligible default app is queued
- **THEN** a confirmation dialog lists those apps, shows the count, and shows an estimated duration before the batch starts

#### Scenario: Dedupe keeps first category order
- **WHEN** messenger and maps both point at the same installed package
- **THEN** that package appears once in the queue at the earlier category’s position

#### Scenario: Vox Tasks/Notes are skipped
- **WHEN** Tasks or Notes resolve to the Vox package
- **THEN** those categories are omitted from the queue and the skip is logged

#### Scenario: Uninstalled package is skipped
- **WHEN** a category has a stored package that is not installed
- **THEN** it is omitted from the queue with a logged uninstalled reason

### Requirement: Sequential Read-Only Batch Runner
`AppExplorerBatchSession` SHALL explore queued apps one after another via the existing `AppExplorerEngine` budgets and read-only guard. Between apps it SHALL return to Home or Vox and wait for the next target foreground. Per-app failure, crash, timeout, or stall SHALL record FAILED or TIMEOUT and continue. Per-app maps and recipes SHALL persist as in single-app mode. The microphone SHALL stay off.

#### Scenario: Failure continues to next app
- **WHEN** exploration of app N fails or times out
- **THEN** that entry is marked FAILED or TIMEOUT and exploration of app N+1 still starts

#### Scenario: Between-app reset
- **WHEN** exploration of one queued app finishes (any status)
- **THEN** the runner returns to Home or Vox and waits for the next target package foreground before exploring it

#### Scenario: Read-only guard unchanged
- **WHEN** a batch explores a messenger app
- **THEN** `ExplorerActionGuard` still refuses editable, checkable, password, and mutating controls

### Requirement: Batch Progress TTS And Cancel
A running batch SHALL show live progress with Stop and speak short index/label TTS for TalkBack without reading nodes. Cancel via explorer Stop, user intervention, or the `action-transparency` overlay Stop (`VoxActionStop` → `onStopRequested`) SHALL end the batch as CANCELLED with a saved partial summary. A11y death or process kill SHALL end as INTERRUPTED without auto-resume.

#### Scenario: Progress announcement
- **WHEN** the batch starts exploring the third of twelve queued apps labeled «Яндекс Карты»
- **THEN** TTS speaks a short «Исследую 3 из 12: Яндекс Карты» (or EN equivalent) without dumping nodes

#### Scenario: User cancel stops queue
- **WHEN** the user presses Stop during batch exploration of app 2 of 8
- **THEN** no further apps are explored, the overlay is hidden, and the batch status is CANCELLED with a partial summary

#### Scenario: Overlay Stop cancels batch via action-transparency
- **WHEN** a default-apps batch is running and `ActionAutomationHooks.onStopRequested` fires from `VoxActionStop`
- **THEN** the batch queue stops immediately as CANCELLED with a partial summary and does not start the next app

#### Scenario: Accessibility death interrupts without resume
- **WHEN** `VoxAccessibilityService` unbinds mid-batch
- **THEN** the batch ends as INTERRUPTED, partial summary is saved, and no automatic restart occurs after the service reconnects

#### Scenario: Process kill recovers as interrupted
- **WHEN** the Vox process dies mid-batch and starts again
- **THEN** the saved partial summary is shown as INTERRUPTED and the batch does not resume

### Requirement: Combined Batch Summary And Share
After a batch completes, cancels, or is interrupted, the system SHALL produce one combined summary with an entry per attempted app (status, steps, duration, screens, recipes found) and SHALL share it as an anonymized file via `SelfCheckRedactor`-style redaction with no personal data.

#### Scenario: Share redacts personal data
- **WHEN** the user shares a batch summary that somehow contained an email or phone-like string in a note field
- **THEN** the exported file has those values redacted while package names and status codes remain readable

#### Scenario: Partial summary after cancel
- **WHEN** the user cancels after two of five apps finished
- **THEN** the summary includes entries for the completed apps and marks the batch CANCELLED

### Requirement: Batch Status Aggregation And Skipped Listing
After a default-apps batch finishes without cancel/interrupt, the system SHALL set batch status to `COMPLETED` or `COMPLETED_WITH_ERRORS`, include per-status counts, skipped reasons, settle/recovery metrics, and a redacted share report. Overlay Stop and a11y-death INTERRUPTED behaviour remain unchanged.

#### Scenario: Errors flip batch status
- **WHEN** any explored app ends as `FAILED` or `LOST_APP`
- **THEN** the batch status is `COMPLETED_WITH_ERRORS` and status counts include those apps

#### Scenario: Skipped apps listed
- **WHEN** the queue skipped Vox Tasks and an unassigned category
- **THEN** the shared report lists those skips with reasons `vox_self` and `not_assigned`

#### Scenario: Metrics in report
- **WHEN** an app explored with average settle 420 ms and 2 recoveries
- **THEN** the report line includes `settle_avg_ms=420` and `recoveries=2`

### Requirement: Structural Fingerprint For Explorer Progress
Explorer settle, stall and screen-progress detection SHALL use a structural fingerprint built from node class, viewId and the clickable/scrollable layout. It SHALL ignore numeric-only or time-like text changes, chart/graph nodes, `liveRegion` nodes and progress bars. Progress SHALL mean a new structural screen or a new recipe. Settle SHALL stop waiting at its maximum wait and proceed.

#### Scenario: Live CGM content keeps the same fingerprint
- **WHEN** a screen only changes its glucose value, timer, chart, live region or progress bar
- **THEN** the structural fingerprint stays equal and no new screen is recorded

#### Scenario: Text churn is not progress
- **WHEN** taps only produce text changes without a new structural screen or recipe
- **THEN** each such tap counts toward the stall limit

#### Scenario: New screen or recipe resets stall tracking
- **WHEN** a settled tap opens a new structural screen or records a new recipe
- **THEN** the no-progress streak is reset

#### Scenario: Settle caps on animating UI
- **WHEN** a screen keeps changing throughout the settle window
- **THEN** the engine proceeds once the maximum settle wait is reached

### Requirement: Consistent Explorer Time And Stall Statuses
An exhausted per-app time budget SHALL map to `BUDGET_REACHED` with detail `time_budget_reached`. A genuine stall SHALL map to `FAILED` with detail `stall`. The system SHALL NOT emit a `TIMEOUT` status in enums, reports or UI strings. A finished batch SHALL be `COMPLETED_WITH_ERRORS` whenever any app is `FAILED` or `LOST_APP`.

#### Scenario: Time budget reached
- **WHEN** exploration stops because the per-app time budget elapsed
- **THEN** status is `BUDGET_REACHED` with detail `time_budget_reached`

#### Scenario: Genuine stall
- **WHEN** the explorer stall detector trips
- **THEN** status is `FAILED` with detail `stall`

#### Scenario: Stalled app marks the batch
- **WHEN** a finished batch contains an app that failed with `stall`
- **THEN** the batch status is `COMPLETED_WITH_ERRORS`

### Requirement: Strict Explorer Step Budget
The engine SHALL check the step budget before every exploration action so `stepsTaken` never exceeds `maxSteps`. Recovery Back and relaunch actions SHALL be counted separately as `recoverySteps` and reported as `recovery_steps` when non-zero.

#### Scenario: Recovery after the last step
- **WHEN** `maxSteps` is 30 and the 30th step needs two recovery Back presses
- **THEN** the report shows `steps=30 recovery_steps=2`

### Requirement: Explorer Scenarios Tab
Settings «Исследователь приложений» SHALL expose two tabs: Exploration (existing read-only maps / batch) and Scenarios («Сценарии»). The Scenarios tab SHALL list scenarios grouped by default-app category with compact ≤2-line rows, an enable switch per row, per-category and global «run enabled» actions, a FAB to add a custom scenario, and TalkBack-friendly semantics using the dark forest-green MaterialTheme.

#### Scenario: Tabs switch surfaces
- **WHEN** the user opens App Explorer and selects «Сценарии»
- **THEN** the Scenarios list is shown instead of the exploration map list, without leaving the Explorer route

#### Scenario: Enable switch persists
- **WHEN** the user toggles a scenario’s enable switch
- **THEN** the enabled flag is persisted offline and restored on next open

### Requirement: Scenario Model And Persistence
The system SHALL model each `Scenario` with `id`, `categoryId` (default-app category key), title, `type` (`BUILTIN` | `CUSTOM`), `enabled`, prompt/goal text, optional ordered sub-steps, optional verifier id, `mutating`, and optional `cleanupScenarioId`. Builtin pack definitions SHALL live in versioned code with RU/EN titles. Enabled overrides for builtins and all custom scenarios SHALL persist in `vox_local.db` with a schema migration and a migration unit test.

#### Scenario: Builtin pack merge
- **WHEN** the Scenarios registry loads
- **THEN** code-defined builtins are merged with persisted enable flags and custom rows without duplicating ids

#### Scenario: Migration preserves prior data
- **WHEN** an existing v2 database upgrades
- **THEN** tasks and notes remain intact and scenario tables are created

### Requirement: Builtin Scenario Packs Are Safe
Builtin packs MUST NOT send messages or email, place calls, purchase, or post. Other categories MAY only include safe non-sending scenarios. Builtin scenarios SHALL run as deterministic routines that refuse such controls.

#### Scenario: No sending builtins
- **WHEN** the builtin registry is inspected
- **THEN** no builtin scenario prompt or step instructs sending a message, email, call, purchase, or public post

### Requirement: Clocks Builtin Pack
The Clocks pack SHALL provide `alarm.create|edit|disable|enable|delete`, `timer.start|stop`, `stopwatch.start|stop`, and `worldclock.add_city` with cleanup, using idempotent `set_toggle`, `AlarmGoalVerifier`, and safe vertical-list scroll.

#### Scenario: Alarm delete is labeled
- **WHEN** `alarm.delete` runs
- **THEN** it targets only the «Vox тест» alarm created by the run (or skips if that artifact cannot be identified)

#### Scenario: World clock unsupported
- **WHEN** the target clock app has no world clock UI
- **THEN** `worldclock.add_city` is recorded as `UNSUPPORTED` without failing the whole batch

### Requirement: Custom Scenarios Via Agent Pipeline
Custom scenarios SHALL store a user title and plain prompt plus category (or assigned default app). Running a custom scenario SHALL submit the prompt through the normal ReAct agent pipeline with that category’s default app as the intended target, including existing ConfirmationGuard rules (channel-less generic send asks; deletes always ask).

#### Scenario: Custom add and run
- **WHEN** the user adds a custom scenario via FAB / QuickAdd and runs it
- **THEN** the agent receives the prompt and the result is recorded as PASSED, FAILED, SKIPPED, or UNSUPPORTED

#### Scenario: Custom delete UI
- **WHEN** the user taps trash on a custom scenario
- **THEN** a confirmation dialog is shown before the row is removed from storage

### Requirement: Scenario Runner And Batch Modes
The system SHALL support running a single scenario, all enabled scenarios for one category/app, or all enabled scenarios across default apps sequentially, reusing batch-runner lifecycle patterns (progress, Home between targets, continue-on-failure, no auto-resume after kill). Overlay Stop SHALL cancel the scenario run immediately. The microphone SHALL stay off during runs. The engine SHALL NOT TTS-read all screen nodes.

#### Scenario: Stop cancels promptly
- **WHEN** the user presses overlay Stop during a scenario batch
- **THEN** the active scenario and remaining queue stop immediately, bounded cleanup of run-created artifacts follows, and partial results are kept

#### Scenario: Run all enabled
- **WHEN** the user confirms «Запустить все включённые»
- **THEN** enabled scenarios for assigned, launchable, non-sensitive default apps run sequentially

### Requirement: Delete Safety And Mutating Cleanup
Before a run that includes delete or removal steps, the UI SHALL show a confirmation dialog listing exactly what will be created and deleted. Delete steps MAY only target artifacts the run itself created (tracked by label and/or time window). If the artifact cannot be positively identified, the delete SHALL be skipped and reported. Mutating builtin scenarios SHALL always attempt their cleanup scenario after failure or Stop when possible, and report leftovers honestly.

#### Scenario: Confirmation lists artifacts
- **WHEN** a run includes creating then deleting «Vox тест»
- **THEN** the confirmation copy names that artifact before the run starts

#### Scenario: Unidentifiable delete is skipped
- **WHEN** cleanup cannot positively identify the run-created artifact
- **THEN** delete is skipped, status reflects the skip, and no other user data is deleted

### Requirement: Scenario Results And Shareable Report
Each scenario result SHALL record `PASSED | FAILED | SKIPPED | UNSUPPORTED`, steps, duration, verifier detail, and cleanup status. The system SHALL produce an anonymized shareable report file through the existing redactor, consistent with batch exploration report hygiene. Successful scenario runs MAY feed ActionMemory / recipes the same way normal successful agent turns do.

#### Scenario: Report is redacted
- **WHEN** a scenario batch summary is shared
- **THEN** secrets and personal identifiers are scrubbed by the SelfCheck-style redactor

### Requirement: Generic Post-Run Media Cleanup
After every Explorer app (single or batch) and every Scenario, regardless of category, the system SHALL run media cleanup in `finally` (including Overlay Stop, using a quick path).

#### Scenario: Cleanup after non-media category
- **WHEN** Explorer finishes mapping a browser or calendar package that opened video/audio
- **THEN** cleanup still checks that package’s PiP/floating windows and sessions and reports the cleanup fields

#### Scenario: Stop uses quick cleanup
- **WHEN** the user presses Overlay Stop mid-run
- **THEN** cleanup still attempts a bounded pause+close for the current package without long retries

### Requirement: Targeted Pause Only
Cleanup SHALL pause only media sessions of the tested package that started during that test (using the pre-test session snapshot). The system MUST NOT send untargeted global media keys (`KEYCODE_MEDIA_PAUSE` or equivalent). In-app a11y pause taps inside the target package remain allowed. If no targeted session or a11y control is available, cleanup SHALL report `media_paused=no` with reason `no_targeted_control`. Pre-existing playback MUST NOT be paused.

#### Scenario: Pre-existing music untouched
- **WHEN** music from another app was already active before the test and the tested package started no new session
- **THEN** cleanup does not pause that session and leaves it alone

#### Scenario: No targeted control
- **WHEN** the tested package started playback but session pause and in-app a11y pause both fail
- **THEN** `media_paused=no` and `cleanup_detail` includes `no_targeted_control`

### Requirement: PiP And Mini-Player Dismiss
Cleanup SHALL dismiss PiP windows (`AccessibilityWindowInfo.isInPictureInPictureMode`) and floating/mini-player windows from the tested package. YouTube miniplayer ✕ MAY exist only as one app-specific helper on top of the generic close path. VLC PiP/popup and background audio MUST be covered by the same generic path.

#### Scenario: VLC PiP dismissed
- **WHEN** VLC left a PiP or popup player after the test
- **THEN** cleanup dismisses it and `pip_left=no` when successful

### Requirement: Media Cleanup Report Fields
Each Explorer app result and Scenario result SHALL record `media_paused` (`yes|no|n/a`), `app_closed` (`yes|no`), `pip_left` (`yes|no`), `media_notification` (`gone|paused|playing|n/a`), and a short machine `cleanup_detail`.

#### Scenario: Playing leftover fails cleanup
- **WHEN** after close the tested package’s media notification still shows playing
- **THEN** `media_notification=playing`, cleanup is treated as failed, and the batch becomes `COMPLETED_WITH_ERRORS`

### Requirement: Cleanup Failure Warning
If cleanup leaves active playback (`media_notification=playing` or an unpaused session started by the test), the batch status SHALL be `COMPLETED_WITH_ERRORS` and the user SHALL hear a short spoken warning. The microphone SHALL stay off; the engine MUST NOT TTS-read all screen nodes.

#### Scenario: Spoken warning on leftover playback
- **WHEN** a batch finishes with at least one cleanup failure from leftover playback
- **THEN** the user hears a short warning and the batch status is `COMPLETED_WITH_ERRORS`

### Requirement: Media Notification Controls Builtin
Builtin packs for `local_music`, `streaming_music`, `local_video`, `streaming_video`, and `audiobooks` SHALL include a `*.notification_controls` scenario that starts playback, opens the shade with `GLOBAL_ACTION_NOTIFICATIONS`, and exercises that package’s media notification.

#### Scenario: Shade pause/play/pause
- **WHEN** `streaming_music.notification_controls` runs and a media notification for the package is present
- **THEN** pause, play, and pause again each verify paused/playing state before the shade is dismissed

### Requirement: Strict Package Shade Matching
Shade control clicks MUST match the tested package via a11y package name (strict). The system MUST NOT fall back to another app’s media notification. If the package’s media notification cannot be matched, the scenario SHALL be `UNSUPPORTED` or `SKIPPED` with a machine reason (not a failure).

#### Scenario: Unmatched shade is unsupported
- **WHEN** the shade has media controls only for a different package
- **THEN** status is `UNSUPPORTED`/`SKIPPED` with reason `package_notification_unmatched` and no foreign controls are pressed

#### Scenario: Missing notification is not a failure
- **WHEN** the shade has no media controls for the package
- **THEN** the scenario status is `UNSUPPORTED` or `SKIPPED` with a machine reason and the batch is not failed solely for that reason

### Requirement: Opportunistic Notification Controls For Any Package
After any Explorer or Scenario run for any category, when the tested package posted a media notification during that test, the system SHALL run the same shade pause/play/pause verification (unless the scenario itself was already `*.notification_controls`). Lock-screen checks remain optional and MUST be skipped when unlocked; the device MUST NOT be locked.

#### Scenario: Browser left a media notification
- **WHEN** Explorer finishes a browser package that posted a media notification during the run
- **THEN** shade notification controls are exercised for that package and recorded in `cleanup_detail`

### Requirement: Media Session Access Self-Check
Self-Check SHALL report whether Notification Listener / MediaSession access is available for media cleanup and notification scenarios. The system MUST NOT silently prompt or auto-enable the listener.

#### Scenario: Listener disabled is WARN
- **WHEN** Self-Check runs and the media notification listener is not enabled
- **THEN** the item is WARN/FAIL with a note that session-based pause/verify is limited, without opening Settings automatically

### Requirement: Verified App Close Via Recents
After each Explorer app and each Scenario (or at the end of a consecutive package
group), cleanup SHALL close the tested package for real: HOME, open Recents
(`GLOBAL_ACTION_RECENTS`), dismiss that package’s task card via a11y dismiss /
close control / swipe gesture, HOME again, then
`ActivityManager.killBackgroundProcesses(pkg)`.

#### Scenario: Background is not closed
- **WHEN** the tested package is only sent HOME / backgrounded
- **THEN** cleanup does not report `app_closed=yes` with `already_background` as success

#### Scenario: HyperOS Recents card dismissed
- **WHEN** HyperOS Recents (`com.miui.home`) shows the tested package’s task card
- **THEN** cleanup dismisses only that card, verifies it is gone, and sets
  `closed_via=recents_dismiss`

#### Scenario: Vox never closed
- **WHEN** cleanup runs after a scenario
- **THEN** Vox’s own Recents card is never dismissed

### Requirement: App Close Report Honesty
Cleanup SHALL record `closed_via` (`recents_dismiss|kill_bg|none`) and set
`app_closed=yes` ONLY when the Recents card is verified absent. Otherwise `app_closed=no` with a
machine reason such as `recents_card_not_found` or `dismiss_failed`. A failed
close SHALL make the batch `COMPLETED_WITH_ERRORS`. The system MUST NOT use Clear
All and MUST NOT dismiss cards for packages not tested in the run.

#### Scenario: Failed dismiss is honest
- **WHEN** the Recents card cannot be found or dismiss fails
- **THEN** `app_closed=no`, `closed_via=none`, and cleanup is treated as failed

#### Scenario: Closed via Recents dismiss
- **WHEN** cleanup dismisses the package’s Recents card and verifies it is gone
- **THEN** `app_closed=yes` and `closed_via=recents_dismiss` (or `kill_bg` when only
  process kill completed the close)

### Requirement: Media Playback Start Strategies
Builtin media scenarios (`*.play_pause_next`, `*.notification_controls`) SHALL use
per-app strategies (VLC, Yandex Music, YouTube) with a generic fallback and
start playback by finding a play control (play / воспроизвести / слушать /
смотреть / shuffle / перемешать) or, failing that, opening library/home/feed and
tapping the first playable item, then verifying via media session or toggled
play/pause before continuing pause/next/notification steps.

#### Scenario: No visible play control uses library item
- **WHEN** the media app foreground has no play control but shows a playable list item
- **THEN** the scenario taps that item, verifies playback, and continues

#### Scenario: Missing play control after fallbacks
- **WHEN** no play control and no playable item can be activated
- **THEN** the play step is `UNSUPPORTED` with a machine reason such as `no_play_control`

### Requirement: Optional Media Next Step
For `*.play_pause_next`, when play and pause succeed but next is absent, the
scenario SHALL be `PASSED` with step `next:UNSUPPORTED`. Missing next MUST NOT
make the whole scenario `UNSUPPORTED`.

#### Scenario: Audiobook without next
- **WHEN** play and pause pass and no next control exists
- **THEN** status is `PASSED` and the next step is recorded as `UNSUPPORTED`

### Requirement: Notification Controls Status Honesty
For `*.notification_controls`, if shade pause/play/pause_again controls matched
and passed, the scenario SHALL be `PASSED`. Shade dismissal SHALL use BACK or
`GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE`. Unmatched package notifications MUST
NOT record control steps as `PASSED`.

#### Scenario: Controls passed means scenario passed
- **WHEN** shade, pause, play_notif, and pause_again all pass
- **THEN** scenario status is `PASSED` even if dismiss is best-effort

### Requirement: Prerequisite Failure Skip
Scenarios that depend on an artifact or state from a previous scenario SHALL be
`SKIPPED` with `prerequisite_failed` when that prerequisite failed.

#### Scenario: Timer stop after failed start
- **WHEN** `clocks.timer.start` failed and `clocks.timer.stop` is queued
- **THEN** stop is `SKIPPED` with `prerequisite_failed` and is not reported PASSED

### Requirement: Xiaomi Clock Tab Selection
Builtin Clock scenarios for Xiaomi/HyperOS SHALL select bottom tabs by text or
content description, falling back to selected-tab state, and MUST NOT scroll the
horizontal ViewPager to change tabs.

#### Scenario: Alarm tab without ViewPager scroll
- **WHEN** HyperOS Clock shows OriginalViewPager and bottom tabs
- **THEN** alarm tab selection taps the Будильник tab (or uses selected state) without
  horizontal ViewPager scroll

### Requirement: Xiaomi Clock Timer And Stopwatch Start
Timer start SHALL pick a duration (or preset) then press start. Stopwatch start
SHALL find start by description/id (start/старт/начать) or the large round button.

#### Scenario: Timer needs duration then start
- **WHEN** Xiaomi timer tab shows duration pickers and a start control
- **THEN** the scenario sets a duration and presses start

### Requirement: World Clock Cleanup Completeness
World-clock cleanup SHALL remove the city added by the run (long-press then delete,
or edit mode then remove, with delete confirmation) and verify it is gone. A leftover
world city SHALL make the batch `COMPLETED_WITH_ERRORS`. Alarms stay in the system
Clock app; Vox MUST NOT add Vox-owned alarm stores.

#### Scenario: World city leftover fails batch
- **WHEN** worldclock cleanup cannot remove the city added by the run
- **THEN** cleanup fails with leftover `world_city` and batch is `COMPLETED_WITH_ERRORS`

### Requirement: Gmail Search Text Entry
Gmail search scenarios SHALL tap the search bar first, re-resolve the real EditText
after focus change, then `ACTION_SET_TEXT`, falling back to IME paste or clipboard
when SET_TEXT fails.

#### Scenario: Gmail search after focus
- **WHEN** Gmail search control is not yet an EditText
- **THEN** the executor taps it, re-reads nodes, and types into the focused EditText

### Requirement: Browser Title Via Google
Builtin browser scenarios, explorer fixtures, and tests that previously used
`example.com` for open-and-read-title SHALL use `https://google.com` and verify
title "Google" or domain `google.com` via omnibox, tab title, page heading, or
WebView content after settle.

#### Scenario: Google title accepted
- **WHEN** the browser opens `https://google.com` and the omnibox or heading shows
  Google / google.com
- **THEN** verify passes

### Requirement: Device ROM Profile Detection
The system SHALL detect a device/ROM profile at runtime from `Build.MANUFACTURER`,
`Build.BRAND`, `Build.MODEL`, the ROM name and version, and the `versionName` of
the clock app, the Recents host, and SystemUI.

#### Scenario: HyperOS version detected
- **WHEN** `ro.mi.os.version.incremental` is `OS3.0.303.0.WOCCNXM`
- **THEN** the detected profile is `HyperOS 3.0.303.0`

#### Scenario: Other skins detected
- **WHEN** One UI or ColorOS properties are present
- **THEN** the profile names that ROM family and version

### Requirement: Profile-Keyed Strategy Selection
OEM-specific scenario strategies SHALL be keyed by ROM profile and target app
version. The exact verified profile `HyperOS 3.0.303.0` SHALL use `oem_verified`,
the same HyperOS major or minor SHALL use `oem_compatible_untested`, and any
other skin SHALL use `generic`.

#### Scenario: Verified profile
- **WHEN** the profile is `HyperOS 3.0.303.0` and the target app is the verified package
- **THEN** the strategy tier is `oem_verified`

#### Scenario: Compatible HyperOS build
- **WHEN** the profile is another HyperOS 3.x build
- **THEN** the strategy tier is `oem_compatible_untested`

#### Scenario: Other skin
- **WHEN** the ROM is One UI, ColorOS, stock Android, or unknown
- **THEN** the strategy tier is `generic`

### Requirement: Separate OEM Strategy Classes
Clock, Recents, and media-control behavior SHALL live in separate per-OEM
strategy classes with generic counterparts. Safety rules SHALL apply to every
strategy, and the generic strategy SHALL abort on ambiguity.

#### Scenario: Generic ambiguity aborts
- **WHEN** the generic strategy finds more than one candidate for a destructive action
- **THEN** it performs no destructive action

#### Scenario: Agent fallback for generic read-only steps
- **WHEN** a read-only scenario fails under the generic strategy
- **THEN** it is retried once through the normal agent path and re-verified

### Requirement: Profile Fields In Scenario Reports
Every scenario result SHALL report `profile=<rom version>` and
`strategy=oem_verified|oem_compatible_untested|generic`. The batch header SHALL
include `device_profile=…` and `verified_profile=HyperOS 3.0.303.0`.

#### Scenario: Report carries profile
- **WHEN** a batch summary is formatted
- **THEN** the header shows both profile fields and each result shows `profile` and `strategy`

### Requirement: Calibration Flag On Non-Verified Failures
When a step fails under a non-verified profile, the result SHALL be `FAILED`
with `needs_calibration=true`, or `UNSUPPORTED` with reason `profile_unverified`
when no generic strategy exists.

#### Scenario: Failure on another skin
- **WHEN** a scenario step fails under `generic` or `oem_compatible_untested`
- **THEN** the result has `needs_calibration=true`

#### Scenario: Failure on the verified profile
- **WHEN** a scenario step fails under `oem_verified`
- **THEN** `needs_calibration` is not set

### Requirement: Xiaomi Selection-Mode Alarm Delete
On HyperOS Clock, alarm delete and cleanup SHALL long-press the card holding the
time and «Vox тест», verify that selection mode holds exactly that one card,
then press «Удалить», confirm if asked, and verify the card is gone.

#### Scenario: Wrong selection aborts
- **WHEN** selection mode checks another alarm or more than one item
- **THEN** the routine presses ✕ and fails without deleting

#### Scenario: Alarm card identification
- **WHEN** `alarm.edit` or `alarm.delete` looks for the test alarm
- **THEN** it matches the card by the «Vox тест» label plus time

### Requirement: Stale Test Alarm Cleanup
At clocks pack start the system SHALL remove stale alarms labelled «Vox тест»
left by previous runs, using the same delete routine.

#### Scenario: Stale alarm removed
- **WHEN** a previous run left a «Vox тест» alarm
- **THEN** it is removed before the pack runs and user alarms stay intact

### Requirement: Timer Running Verification
A timer SHALL count as running when the countdown changes between two snapshots,
pause/stop/reset controls are present, or the start button is gone.

#### Scenario: Unlabelled running timer
- **WHEN** the countdown text changes between two snapshots
- **THEN** the timer is verified as running

### Requirement: Mandatory Timer And Stopwatch Cleanup
After timer and stopwatch scenarios the system SHALL stop, reset, and remove any
state the run may have created, whatever the verifier reported. A skipped
dependent scenario MUST NOT skip that cleanup. A leftover timer SHALL make the
batch `COMPLETED_WITH_ERRORS`.

#### Scenario: Failed verifier still cleans up
- **WHEN** `timer.start` fails verification and `timer.stop` is skipped
- **THEN** cleanup still returns the timer to idle

### Requirement: Stopwatch Start Discovery
Stopwatch start SHALL be found by id or description, falling back to the largest
clickable round button in the lower half, and verified by changing digits. Node
candidates SHALL be logged without user text.

#### Scenario: Unlabelled round button
- **WHEN** the stopwatch start button has no text
- **THEN** the large round button in the lower half is pressed

### Requirement: Persistent World-City Leftovers
Test-created world cities SHALL be stored persistently and removed at pack start.
A city Vox did not create MUST NOT be deleted; the scenario SHALL choose another
test city instead.

#### Scenario: User-owned city is kept
- **WHEN** «Токио» exists and Vox did not record it
- **THEN** another city is used and «Токио» stays

#### Scenario: Recorded leftover removed
- **WHEN** a city recorded by Vox is still present at pack start
- **THEN** it is removed and verified gone before the test

### Requirement: HyperOS Recents Matching
HyperOS Recents matching SHALL use the app label, known aliases, and content
descriptions partially and case-insensitively, and SHALL scroll Recents to find
the card.

#### Scenario: Alias label finds Contacts
- **WHEN** Recents shows «Контакты» for `com.android.contacts`
- **THEN** that card is matched

### Requirement: Final Recents Sweep
After the batch the system SHALL dismiss Recents cards of every package tested
in the run and every app that came to the foreground during it, never touching
Vox or other apps, and SHALL report `apps_left_open=[…]`.

#### Scenario: Side-effect app closed
- **WHEN** Contacts came to the foreground during the run
- **THEN** the final sweep dismisses its card

### Requirement: VLC And Yandex Music Start
VLC SHALL start from Audio → Songs or Video and report `UNSUPPORTED` /
`no_local_media` for an empty library, skipping permission or onboarding screens
without granting permissions. Yandex Music SHALL start from «Моя волна», the
main play button, or a collection track.

#### Scenario: Empty VLC library
- **WHEN** the VLC library has no items
- **THEN** the status is `UNSUPPORTED` with `no_local_media`

### Requirement: HyperOS Control Center Media Controls
On HyperOS, media controls SHALL be searched in the notification shade and the
Control Center, pressed only when attributable to the target package by app
label or media title, and dismissed with BACK.

#### Scenario: Control Center media matched
- **WHEN** the target app's media player is shown in Control Center
- **THEN** its controls are exercised and Control Center is dismissed with BACK

#### Scenario: Unattributable controls
- **WHEN** Control Center controls cannot be attributed to the target package
- **THEN** the result is `UNSUPPORTED` and no control is pressed

### Requirement: Alarm Cleanup By Snapshot Diff
Alarm create SHALL persist a fingerprint of the alarm list before creation and the
intended time. Cleanup SHALL treat a run-created alarm as the single new card
versus that snapshot at the intended time. When the diff is not exactly one card,
cleanup MUST NOT delete or toggle any alarm. Exact-label matching SHALL remain
required when a label is present.

#### Scenario: Unlabelled alarm found by diff
- **WHEN** create fails after an unlabeled card appears at the intended time
- **THEN** cleanup identifies that single new card via the pre-create snapshot

#### Scenario: Ambiguous diff deletes nothing
- **WHEN** zero or more than one new card appears at the intended time
- **THEN** cleanup deletes nothing and reports an enabled leftover

### Requirement: Alarm Disable Fallback
After selection-mode delete fails, when the run-created card is positively
identified, cleanup SHALL switch that alarm OFF, verify it is off, and report
`leftover=alarm_disabled`. An enabled leftover SHALL be `leftover=alarm_enabled`.
User alarms MUST never be deleted or toggled.

#### Scenario: Delete fails then disable
- **WHEN** selection delete fails but the card is uniquely identified
- **THEN** the alarm is switched off and leftover is `alarm_disabled`

### Requirement: Strict Timer And Stopwatch Idle
Timer and stopwatch stop SHALL distinguish `RUNNING`, `PAUSED`, `IDLE`, and
`UNKNOWN`. Only `IDLE` (duration picker or presets back, with no resume / reset /
cancel control) MAY pass. `PAUSED` and `UNKNOWN` MUST fail. After pausing, the
routine SHALL press cancel/reset/stop, reopen the tab, and re-verify. A leftover
timer notification MUST fail the stop.

#### Scenario: Paused timer is not idle
- **WHEN** the timer shows resume and cancel after pause
- **THEN** stop does not report `clock_idle` until cancel returns true idle

#### Scenario: Stopwatch reset to zero
- **WHEN** stopwatch stop runs
- **THEN** it pauses, resets, and verifies a zero readout

### Requirement: Clock Scenarios Skip Media Controls
Clock package scenarios SHALL NOT run media notification controls or pause
playback attributed to the clock's ongoing notification. Foreign playback MUST
never be paused.

#### Scenario: Deskclock cleanup skips media
- **WHEN** media cleanup runs for `com.android.deskclock`
- **THEN** notification controls are not pressed and `media_paused` stays `n/a`
  unless a real media session of that package started during the test

### Requirement: Same-Run World City Removal
World-clock cleanup SHALL remove the city recorded by this run in the same run
and verify it is gone. A city Vox did not record MUST NOT be removed.

#### Scenario: City removed in the same run
- **WHEN** `add_city` recorded a city
- **THEN** cleanup removes that city and clears the leftover record

### Requirement: Unverified Closes Listed In Apps Left Open
`apps_left_open` SHALL include every package whose closing was not verified
(`app_closed` is not `yes`), in addition to any Recents cards still present after
the final sweep.

#### Scenario: Unverified close listed
- **WHEN** Gmail reports `app_closed=no` even if the sweep finds no card
- **THEN** Gmail appears in `apps_left_open`

### Requirement: Final Clock Leftovers Check
Before the batch ends (including after Stop and after failures), the system SHALL
reopen Clock and verify that no run-created alarm, timer, stopwatch, or city
remains, retrying cleanup a bounded number of times. The report header SHALL
include `clock_leftovers=[…]`. Any remaining leftover SHALL set
`COMPLETED_WITH_ERRORS` and speak one short Russian warning naming it.

#### Scenario: Leftover alarm spoken
- **WHEN** the final check still finds a run-created alarm
- **THEN** `clock_leftovers` lists it, batch status is `COMPLETED_WITH_ERRORS`,
  and a short Russian warning is spoken

### Requirement: VLC Empty Versus Permission Codes
VLC `no_local_media` SHALL be reported when the library is confirmed empty
(owner-confirmed on the 2026-12-30 device run). Permission or onboarding screens
without a readable library after skip attempts SHALL use
`media_permission_blocked` or `media_library_unread`, not `no_local_media`.

#### Scenario: VLC permission wall
- **WHEN** VLC shows a permission screen and no library list after skip attempts
- **THEN** the status is `UNSUPPORTED` with `media_permission_blocked`, not
  `no_local_media`

### Requirement: VLC Non-Empty Library Fixtures
Non-empty VLC audio and video paths SHALL be covered by fixtures for play, pause,
notification controls, and cleanup. Ya.Music and YouTube start paths SHALL keep
seeking attributable in-app controls; unattributed shade controls MUST NOT be
pressed.

#### Scenario: VLC non-empty audio and video
- **WHEN** VLC has a local track and a local video
- **THEN** play/pause, notification controls, and cleanup succeed for both
  `local_music` and `local_video`

### Requirement: Alarm Tab Recovery Before Unsupported
Opening the alarm list SHALL exit Clock selection mode and dismiss obvious dialogs,
wait for tab layout, and retry with a bounded number of Back + relaunch attempts
before reporting `no_alarm_tab`. When the alarm page is already showing (alarm
toggles / alarm content with no other clock tab selected), the routine MUST treat
that as success even if the alarm tab node lacks a selected state.

#### Scenario: Already on alarm page
- **WHEN** Clock shows alarm times and no other tab is selected
- **THEN** alarm navigation succeeds without requiring a selected «Будильник» node

#### Scenario: Selection mode at first open
- **WHEN** Clock opens in selection mode from leftover cleanup
- **THEN** selection is cancelled and the alarm tab is sought again before
  `no_alarm_tab`

### Requirement: Clock Tab Tap Before Content Match
When the target Clock tab node is present and not known to be selected, open-tab
SHALL tap that tab. Content-only recognition SHALL be used solely when no tab
strip is visible, and only with evidence unique to that page. Shared
pause/cancel/zero-readout MUST NOT cross-classify Timer and Stopwatch. World
MUST NOT be taken for Alarm.

#### Scenario: Running stopwatch does not skip timer tab
- **WHEN** Stopwatch is running and the Timer tab is present but unselected
- **THEN** the timer scenario taps Timer before acting

#### Scenario: World is not Alarm
- **WHEN** the World page is showing
- **THEN** `clockPageShows(ALARM)` is false

### Requirement: Positive Stopwatch Idle
Stopwatch stop SHALL pass only on positive idle evidence: a visible zero time
readout, or a labelled idle start on a confirmed stopwatch page, with no
pause/reset/cancel and no tick across two samples. Blank screens MUST fail.
An empty before-reset readout MUST NOT count as reset effect. `UNKNOWN` and
`PAUSED` MUST never pass.

#### Scenario: Zero idle stopwatch
- **WHEN** stopwatch shows 00:00, is not ticking, and has no resume/reset
- **THEN** stop reports idle success

#### Scenario: Blank screen is not idle
- **WHEN** stopwatch page has no readout and no start control
- **THEN** `isPositiveStopwatchIdle` is false and stop fails

#### Scenario: Unknown never passes
- **WHEN** stopwatch state is `UNKNOWN` after reset attempts
- **THEN** stop fails with `clock_unknown` and leftover `stopwatch`

### Requirement: World City Cleanup Reason And Stale Sweep
World-city cleanup SHALL write the machine reason code that caused skip/fail into
the scenario report (`cleanup_detail` or equivalent). Batch-start leftover cleanup
SHALL remove cities recorded in the leftover store by earlier runs when deletes are
confirmed. A city the run did not record MUST NOT be deleted.

#### Scenario: Cleanup skip reason visible
- **WHEN** city cleanup is SKIPPED because the artifact could not be identified
- **THEN** the report line includes a machine reason such as `artifact_unidentified`

#### Scenario: Earlier-run city cleared at pack start
- **WHEN** the leftover store holds a city from a prior run and deletes are confirmed
- **THEN** pack-start cleanup removes that city before new scenarios run

### Requirement: Absent Recents Card Honesty
A missing Recents card MAY count as closed ONLY when the list was fully scanned
AND `isProcessRunning == false`. Otherwise close SHALL report
`not_in_recents_unverified`, `app_closed=no`, and keep the package in
`apps_left_open`. Never return `closed=true` from absence after HOME alone.

#### Scenario: Unverified missing card stays open
- **WHEN** Recents has no matching card but process state is unknown or running
- **THEN** close reports `not_in_recents_unverified`, `app_closed=no`, and the
  package remains in `apps_left_open`

#### Scenario: Verified absent after full scan
- **WHEN** Recents was fully scanned and the process is confirmed not running
- **THEN** close may report `not_in_recents` with `app_closed=yes`

#### Scenario: Verification interrupted after dismiss
- **WHEN** the overview disappears during the verification scan
- **THEN** the report shows `app_closed=no` and the package remains in `apps_left_open`

### Requirement: Recents Close Privacy-Safe Evidence
Close reports SHALL include privacy-safe evidence codes only: card count,
`scan_end=yes|no`, `process=yes|no|unknown` — never card titles. Contacts/Phone
alias matching SHALL include Phone / Телефон / Контакты labels for the package.

#### Scenario: Evidence codes without titles
- **WHEN** a missing-card close is reported
- **THEN** cleanup detail includes `cards=`, `scan_end=`, and `process=` without
  card titles

### Requirement: Yandex Music Play Before Blockers
Yandex Music start SHALL try in-app play/vibe first. Session play is allowed only
for a package-bound session when the notification listener is on; unbound media
keys MUST never be sent. Plus/premium banners or title substrings MUST NOT cause
`UNSUPPORTED` before a play attempt.

#### Scenario: Home with Plus banner still tries play
- **WHEN** Ya.Music home shows a Plus banner and playlist titles with those words
- **THEN** start still attempts play and does not return a paywall/login blocker
  before that attempt

### Requirement: Media Blocker Reasons After Failed Start
A playback blocker MAY be reported only after a failed start, and only for
whole-word / exact labels on an actionable control (not titles). Distinct reason
codes remain: `media_not_started`, `media_login_required`, `media_paywall`,
`media_onboarding`, `media_no_network`, `playback_undetected`. Media scenario
diag SHALL include `listener=yes|no`.

#### Scenario: Login wall after failed start
- **WHEN** Ya.Music shows an actionable «Войти» control and playback cannot start
- **THEN** status uses `media_login_required`, not a generic `media_not_playing`

### Requirement: VLC Late Start And Batch Media Ownership
Post-scenario media cleanup SHALL re-check for late-started package-bound
playback and pause it. Sticky batch media ownership SHALL survive artifact
removal after cleanup PASSED. Foreign apps' playback MUST never be paused.
`mediaFailReason` SHALL use `musicBefore`.

#### Scenario: Late start after failed play is cleaned
- **WHEN** `play_pause_next` fails and the package starts playing afterward
- **THEN** cleanup pauses it before the next scenario, which does not return
  `already_in_use`

#### Scenario: Batch-owned playback is not already_in_use
- **WHEN** a prior scenario in the batch started media for the package
- **THEN** the next media scenario does not skip with `already_in_use`

#### Scenario: Pause control remains visible without session access
- **WHEN** targeted pause retries finish with the package pause control still visible
- **THEN** cleanup fails with `media_paused=no` even if the session list is empty

### Requirement: Foreign Playback Is Never Paused
Playback the batch never started MUST skip as `already_in_use` and MUST NOT
be paused by scenario cleanup.

#### Scenario: Pre-existing playback is foreign
- **WHEN** the package is already playing and this batch never started it
- **THEN** the scenario skips with `already_in_use` and playback is not paused
- **AND** neither group cleanup nor the final window sweep dismisses or kills the player

### Requirement: Release Media Ownership After Confirmed Close
Sticky ownership SHALL be released only after cleanup confirms playback paused
(`yes` or `n/a`) and `app_closed=yes`. If pause or close is unknown, ownership
MUST stay. Close is deferred while a later same-package media cleanup is
pending, so ownership stays until close actually runs.

#### Scenario: Ownership released after confirmed pause and close
- **WHEN** batch media is paused and the package is confirmed closed
- **THEN** later playback of that package is not treated as batch-owned

#### Scenario: Unknown close keeps ownership
- **WHEN** pause is confirmed but close is unverified
- **THEN** the batch still owns that package for a late start

### Requirement: Notification Access Off Reason
When package media controls cannot be matched and notification listener access for
Vox is off, the scenario SHALL report `notification_access_off` together with the
unmatched code visible (`package_notification_unmatched`), with a Russian UI hint
worded as a possible cause. Unattributed controls MUST still never be pressed.

#### Scenario: Listener disabled
- **WHEN** notification access is off and no package-matched shade/CC controls exist
- **THEN** outcome reason includes `notification_access_off` and
  `package_notification_unmatched`

### Requirement: Compound Report Codes Stay Visible
Exported `error`, `verifier`, `leftover`, step ids and `clock_leftovers` SHALL
split compound values on `;` and keep each part that matches the machine-code
regex. A failing part MUST be `redacted`. `cleanup_detail` MUST keep complete
codes and MUST NOT cut a code in half.

#### Scenario: Exported report keeps compound unmatched reason
- **WHEN** a scenario result carries the real runner reason
  `notification_access_off;package_notification_unmatched`
- **THEN** `format()` and `formatRedacted()` still contain both codes

#### Scenario: Personal compound part is redacted
- **WHEN** one semicolon-separated part is a personal name or free text
- **THEN** that part is `redacted` and the machine-code part remains

### Requirement: Privacy-Safe Scenario Diagnostics In Report
For non-passed scenarios the shared report SHALL include a compact `diag=` field with
privacy-safe machine tokens only (view ids, classes, control states, detected clock
state, tab count, reason codes, `listener=yes|no`). It MUST NOT include node text,
contentDescription, titles, city names, alarm labels, or contact names. The report
header SHALL include Vox `version` and `versionCode`.

#### Scenario: Failed clock step carries diag
- **WHEN** a clock scenario fails or is unsupported
- **THEN** the report line includes `diag=` without personal text

#### Scenario: Header versions
- **WHEN** a batch report is formatted
- **THEN** it includes `version=` and `versionCode=`

#### Scenario: Unknown diagnostics and free text
- **WHEN** cleanup details or diagnostics contain unknown fields or free text
- **THEN** both report formats reject those tokens while retaining valid technical fields
