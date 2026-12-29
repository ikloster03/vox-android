## ADDED Requirements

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
