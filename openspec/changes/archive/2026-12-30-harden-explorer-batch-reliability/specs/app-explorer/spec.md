## MODIFIED Requirements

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

### Requirement: Bounded Cancellable Traversal
`AppExplorerEngine` SHALL explore with a configurable step budget (default ~30; Settings 30/60/100) and ~60 s time budget, stay inside `targetPackage`, wait for that package after launch before any tap, refuse foreign/SystemUI/IME/launcher/system-bar nodes and blind gesture taps outside the target window, unwind with Back only when depth > 0, recover package exits with at most one Back then `openApp` (no Back spam; exhausted recovery → `LOST_APP`), settle between steps, and remain cancellable without TTS-reading all nodes.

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

## ADDED Requirements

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
