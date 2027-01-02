## MODIFIED Requirements

### Requirement: Bounded Cancellable Traversal
`AppExplorerEngine` SHALL explore with bounded step/time budgets, stay inside `targetPackage`, wait for that package after launch before any tap, refuse foreign/SystemUI/IME/launcher/system-bar nodes and blind gesture taps outside the target window, unwind with Back only when depth > 0, recover package exits with at most one Back then `openApp` (no Back spam; two failed recoveries → `PARTIAL`), and remain cancellable without TTS-reading all nodes.

#### Scenario: External package bounce
- **WHEN** a tap navigates outside the target package
- **THEN** the engine presses Back at most once, records the element as an external exit, and does not tap it again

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

## ADDED Requirements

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
