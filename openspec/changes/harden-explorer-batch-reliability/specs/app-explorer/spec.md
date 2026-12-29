## MODIFIED Requirements

### Requirement: Persistent App UI Map
The system SHALL persist an `AppUiMap` per explored package with `packageName` (unique key), `appLabel`, `appVersionCode`, `appVersionName`, `exploredAtMs`, `status` (`COMPLETED` | `BUDGET_REACHED` | `LOST_APP` | `NOTHING_TO_EXPLORE` | `FAILED`), optional `detail`, `screens`, compact `promptSummary`, and metrics (`stepsTaken`, `settleAvgMs`, `recoveries`). Legacy stored `PARTIAL` maps SHALL still load.

#### Scenario: Save and reload explored map
- **WHEN** exploration of an app completes successfully
- **THEN** the map is written to durable storage keyed by `packageName` and reloads with the same screens and `promptSummary`

#### Scenario: Re-run overwrites prior map
- **WHEN** the user re-runs exploration for the same package
- **THEN** the stored map is replaced (including version fields and screens)

#### Scenario: Legacy PARTIAL loads safely
- **WHEN** a stored map has status string `PARTIAL`
- **THEN** the app does not crash and the map remains deletable / refreshable

### Requirement: Bounded Cancellable Traversal
`AppExplorerEngine` SHALL explore with a configurable step budget (default 30; Settings 30/60/100) and a time budget scaled to it, descend into read-only sub-screens, stay inside `targetPackage`, and remain cancellable without TTS-reading all nodes. It SHALL wait for a stable first snapshot, settle after each action, and recover from leaving the app.

#### Scenario: External package bounce
- **WHEN** a tap navigates outside the target package
- **THEN** the engine recovers without acting on the foreign app, records the element as an external exit, and does not tap it again

#### Scenario: Cancel stops promptly
- **WHEN** the user presses Stop during exploration
- **THEN** traversal stops without further taps and any transient overlay is hidden

#### Scenario: Empty first snapshot waits then relaunches
- **WHEN** no non-empty, stable target snapshot appears within about 5 s of launch
- **THEN** the engine performs one clean relaunch and only then may fail with `empty_target_snapshot`

#### Scenario: Settle between steps
- **WHEN** the engine taps or presses Back during exploration
- **THEN** it waits for UI events to go idle (min ~300 ms, max ~2.5 s) before the next snapshot and logs `settleMs`

#### Scenario: Recovery Back then relaunch then LOST_APP
- **WHEN** the foreground leaves `targetPackage` (ignoring SystemUI, IME and Vox overlays) and Back×N does not restore it
- **THEN** the engine relaunches the target; if still lost or the per-app recovery budget is spent it stops with `LOST_APP`

#### Scenario: External dead-end not revisited
- **WHEN** a tap opens a share sheet, browser intent, or permission dialog
- **THEN** that edge is recorded as a dead end and is not tapped again

#### Scenario: Step budget setting
- **WHEN** the user selects step budget 60 on the explorer screen and starts exploration
- **THEN** `ExplorerConfig.maxSteps` is 60 for that run (default remains 30)

## ADDED Requirements

### Requirement: Honest Exploration Status
The system SHALL report `COMPLETED` only when no unexplored actionable nodes remain, `BUDGET_REACHED` when a budget runs out, `LOST_APP` when recovery is exhausted, `NOTHING_TO_EXPLORE` with a reason hint when nothing can be explored, and `FAILED` with a detail on errors.

#### Scenario: Honest status never fakes COMPLETED
- **WHEN** exploration ends with 0–1 steps and 0 recipes (splash, login wall, or a11y-empty UI)
- **THEN** status is `NOTHING_TO_EXPLORE` with `no_actionable_nodes`, `login_required` or `webview_only`

#### Scenario: Step budget exhausted
- **WHEN** the step budget runs out while actionable nodes remain
- **THEN** status is `BUDGET_REACHED`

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

#### Scenario: Budget re-run hint
- **WHEN** any app ended as `BUDGET_REACHED`
- **THEN** the report notes that such apps can be re-run with a larger step budget
