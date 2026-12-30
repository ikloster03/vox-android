# Spec Delta

## ADDED Requirements

### Requirement: Durable Plan writes

Vox SHALL keep the last committed Plan snapshot recoverable across write failures and corrupted input.

#### Scenario: A write fails before replacement and the process restarts
- **WHEN** a write fails before replacement and the process restarts
- **THEN** the previous snapshot and visible task IDs remain intact and the mutation is reported as failed

#### Scenario: The primary JSON is corrupt and its backup is valid
- **WHEN** the primary JSON is corrupt and its backup is valid
- **THEN** startup restores the last valid snapshot and recovers orphaned active tasks as paused
