# Spec Delta

## ADDED Requirements

### Requirement: Durable Plan writes

Vox SHALL keep the last committed Plan snapshot recoverable across write
failures and corrupted input, publishing the visible list only after a
successful primary commit.

#### Scenario: A write fails before replacement and the process restarts
- **WHEN** a write fails before replacement and the process restarts
- **THEN** the previous snapshot and visible task IDs remain intact and the mutation is reported as failed

#### Scenario: The primary JSON is corrupt and its backup is valid
- **WHEN** the primary JSON is corrupt and its backup is valid
- **THEN** startup restores the last valid snapshot and recovers orphaned active tasks as paused

#### Scenario: Both plan files are unreadable then the user adds a task
- **WHEN** both primary and backup are corrupt and the user successfully adds a task
- **THEN** the damaged files are moved aside under unique names and a fresh committed snapshot is published

#### Scenario: First run with no plan files
- **WHEN** the app starts with neither primary nor backup present
- **THEN** the plan is empty with no load error

#### Scenario: Delete then backup restore does not resurrect removed content
- **WHEN** a task including unconfirmed Telegram message text is deleted and the store is loaded again
- **THEN** neither the task nor the message text returns via the backup

#### Scenario: Callers distinguish not-found from persist-failed
- **WHEN** an add, edit, delete, pause, resume, or completion fails to persist
- **THEN** callers receive a typed persist-failed result and MUST NOT announce the mutation as saved

#### Scenario: Completion save fails while a resend guard is active
- **WHEN** marking a task completed fails to persist
- **THEN** the in-memory Telegram resend guard for that task is not cleared
