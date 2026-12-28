## ADDED Requirements

### Requirement: Timestamp-Aware Goal Verification Across Tools
Post-action goal verification for messengers, email, tasks, and notes SHALL correlate the latest matching item with `taskStartedAt` / `sendStartedAt` via shared `GoalTimestampVerifier`. Stale matches MUST NOT confirm success.

#### Scenario: Structured task/note freshness
- **WHEN** a Vox Task or Note is created/updated with `createdAtMs`/`updatedAtMs` inside `[taskStartedAtMs - 60s .. nowMs + 60s]`
- **THEN** `structuredItemWithinTaskWindow` returns true, and an item two minutes before `taskStartedAt` returns false

#### Scenario: Minute-boundary UI clock
- **WHEN** `taskStartedAt` is 18:29:58 and the latest matching UI item shows `18:30`
- **THEN** the cue matches the task window (minute-display slack)

#### Scenario: UI relative and date cues
- **WHEN** the latest matching item shows «только что» / `just now` or a date header plus `HH:mm`
- **THEN** the verifier parses the cue and accepts only times inside the task window
