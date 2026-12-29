## MODIFIED Requirements

### Requirement: Bounded Cancellable Traversal
`AppExplorerEngine` SHALL explore with a configurable step budget (default ~30;
Settings 30/60/100) and a time budget, stay inside `targetPackage`, and remain
cancellable without TTS-reading all nodes. Stall/settle/progress fingerprints
SHALL use a structural signature that ignores volatile UI. Exploration step
count SHALL never exceed the configured limit; recovery actions MAY be counted
separately as `recoverySteps`. The engine SHALL NOT TTS-read all screen nodes.

#### Scenario: External package bounce
- **WHEN** a tap navigates outside the target package
- **THEN** the engine recovers without acting on the foreign app, records the
  element as an external exit, and does not tap it again

#### Scenario: Cancel stops promptly
- **WHEN** the user presses Stop during exploration
- **THEN** traversal stops without further taps and any transient overlay is
  hidden

#### Scenario: Structural fingerprint ignores live CGM churn
- **WHEN** a screen only changes numeric/time-like text, chart/graph nodes,
  liveRegion nodes, or progress bars between polls
- **THEN** the structural fingerprint used for settle, stall, and screen
  progress stays equal (no false new screen and no false stall from text churn)

#### Scenario: Settle caps on animating UI
- **WHEN** a screen keeps animating within the settle window
- **THEN** after the configured max settle wait the engine proceeds with the
  latest snapshot instead of waiting forever

#### Scenario: Step budget never overshoots
- **WHEN** `maxSteps` is 30 and recovery backs run after the last exploration
  tap
- **THEN** reported `stepsTaken` is ≤ 30 and any recovery actions appear as
  `recoverySteps` (not added past the limit)

#### Scenario: Step budget setting
- **WHEN** the user selects step budget 60 on the explorer screen and starts
  exploration
- **THEN** `ExplorerConfig.maxSteps` is 60 for that run (default remains 30)

### Requirement: Persistent App UI Map
The system SHALL persist an `AppUiMap` per explored package with `packageName`
(unique key), `appLabel`, `appVersionCode`, `appVersionName`, `exploredAtMs`,
honest `status` (`COMPLETED` | `BUDGET_REACHED` | `LOST_APP` |
`NOTHING_TO_EXPLORE` | `FAILED`), optional detail/reason hint, `screens`,
compact `promptSummary`, and metrics (`stepsTaken`, `recoverySteps`,
`settleAvgMs`, `recoveries`). Legacy stored `PARTIAL` SHALL load without
crashing. `TIMEOUT` SHALL NOT be emitted.

#### Scenario: Save and reload explored map
- **WHEN** exploration of an app completes successfully
- **THEN** the map is written to durable storage keyed by `packageName` and
  reloads with the same screens and `promptSummary`

#### Scenario: Re-run overwrites prior map
- **WHEN** the user re-runs exploration for the same package
- **THEN** the stored map is replaced (including version fields and screens)

#### Scenario: Time budget maps to BUDGET_REACHED
- **WHEN** exploration stops because the per-app time budget elapsed
- **THEN** status is `BUDGET_REACHED` with detail `time_budget_reached`

#### Scenario: Genuine stall maps to FAILED
- **WHEN** the explorer stall detector trips on unchanged structural UI
- **THEN** status is `FAILED` with detail `stall` (never `TIMEOUT`)

#### Scenario: Honest status never fakes COMPLETED
- **WHEN** exploration ends with 0–1 steps and 0 recipes (splash, login wall,
  or a11y-empty UI)
- **THEN** status is `NOTHING_TO_EXPLORE` or `FAILED`, never `COMPLETED`

#### Scenario: Legacy PARTIAL loads safely
- **WHEN** a stored map has status string `PARTIAL`
- **THEN** the app does not crash and the map remains deletable / refreshable

## ADDED Requirements

### Requirement: Batch Status Aggregation And Skipped Listing
After a default-apps batch finishes without cancel/interrupt, the system SHALL
set batch status to `COMPLETED` or `COMPLETED_WITH_ERRORS`, include per-status
counts, skipped reasons, settle/recovery metrics, and a redacted share report.
`COMPLETED_WITH_ERRORS` SHALL apply when any app is `FAILED` or `LOST_APP`
(including stall-as-FAILED). Overlay Stop and a11y-death INTERRUPTED behaviour
remain unchanged. Reports SHALL NOT use `TIMEOUT`.

#### Scenario: Errors flip batch status
- **WHEN** any explored app ends as `FAILED` (including stall) or `LOST_APP`
- **THEN** the batch status is `COMPLETED_WITH_ERRORS` and status counts
  include those apps

#### Scenario: Skipped apps listed
- **WHEN** the queue skipped Vox Tasks and an unassigned category
- **THEN** the shared report lists those skips with reasons `vox_self` and
  `not_assigned`

#### Scenario: Metrics in report
- **WHEN** an app explored with average settle 420 ms, 2 recoveries, and 2
  recovery steps
- **THEN** the report line includes `settle_avg_ms=420`, `recoveries=2`, and
  `recovery_steps=2` when recovery steps are non-zero
