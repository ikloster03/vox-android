## ADDED Requirements

### Requirement: Recover orphaned IN_PROGRESS Plan tasks on startup
When the Plan store loads (app process start / `PlanRepository` initialization), any task still marked `IN_PROGRESS` from a previous dead or crashed process MUST be rewritten to `PAUSED` with a clear human note that the run was interrupted by a restart or crash. Orphaned «Активна» rows MUST NOT remain permanently active after process death.

#### Scenario: Leftover Active task becomes paused
- **WHEN** `plan_tasks.json` contains a task with status `IN_PROGRESS` and the app starts a new process
- **THEN** that task is persisted as `PAUSED` with a note indicating interruption by crash/restart, and the Plan UI no longer shows it as permanently «Активна» without a live run

#### Scenario: Healthy in-session IN_PROGRESS is unchanged until interrupt
- **WHEN** a live agent turn marks a task `IN_PROGRESS` during the same process lifetime
- **THEN** recovery does not rewrite that in-memory active run until the process dies or an explicit pause/fail/complete path runs
