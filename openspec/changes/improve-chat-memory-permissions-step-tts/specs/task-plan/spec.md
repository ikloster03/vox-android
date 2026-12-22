## ADDED Requirements

### Requirement: Persist Plan on start and interrupt
When a user task begins (Chat, Voice Interaction, or Test), the system SHALL immediately persist a Plan task as `IN_PROGRESS` with the instruction text. On any interruption — user/auto pause, agent error/exception, coroutine cancellation, or explicit session cancel — the active run MUST be persisted as `PAUSED` with `lastCompletedStep` when known and a clear human description, so the task remains visible on the Plan tab for resume. Completing successfully MAY mark the same task `COMPLETED`.

#### Scenario: Start writes Plan immediately
- **WHEN** the user starts a new automation instruction
- **THEN** diagnostics include an `ActionStep` RUNNING line and Plan contains an `IN_PROGRESS` task for that instruction before tools finish

#### Scenario: Error or cancel leaves a paused Plan task
- **WHEN** the agent turn fails, is cancelled, or the session cancels while a run is active
- **THEN** Plan stores a `PAUSED` task with the original instruction and last completed step when available

#### Scenario: New task is not blocked by a stale pause
- **WHEN** the tracker is left `PAUSED` from a prior run and the user issues a new instruction
- **THEN** the new instruction starts a fresh run (after persisting the prior pause if needed) instead of being silently ignored

### Requirement: No false auto-pause from system UI
Auto-pause MUST ignore `com.android.systemui`, other system packages, and Vox's own package, and MUST ignore non-interaction window/content change events.

#### Scenario: Systemui window change does not pause
- **WHEN** accessibility reports activity from `com.android.systemui` during a RUNNING task
- **THEN** execution is not auto-paused solely for that package
