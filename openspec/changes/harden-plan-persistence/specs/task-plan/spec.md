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

#### Scenario: Quarantine move fails
- **WHEN** both plan files are corrupt and moving a damaged file aside fails
- **THEN** the mutation fails, the damaged files stay in place, and the next write still attempts quarantine

#### Scenario: Temporary I/O error does not wipe the plan
- **WHEN** the primary cannot be read because of a temporary I/O error and a mutation is requested
- **THEN** the store retries the load and either applies the mutation to the recovered snapshot or fails without changing either file

#### Scenario: Corrupt primary and unreadable backup
- **WHEN** the primary is corrupt and the backup cannot be read because of an I/O error
- **THEN** the store reports an I/O error and does not quarantine the backup

#### Scenario: Backup refresh fails after delete
- **WHEN** a delete commits and refreshing the backup fails
- **THEN** the stale backup is removed or retried so a later corrupt primary cannot resurrect the deleted task or unconfirmed message text

#### Scenario: Pause save fails
- **WHEN** pausing a run fails to persist
- **THEN** the overlay is already hidden, the row stays at the last committed status, and the user hears that the pause was not saved

#### Scenario: First run with no plan files
- **WHEN** the app starts with neither primary nor backup present
- **THEN** the plan is empty with no load error

#### Scenario: Delete then backup restore does not resurrect removed content
- **WHEN** a task including unconfirmed Telegram message text is deleted and the store is loaded again
- **THEN** neither the task nor the message text returns via the backup

#### Scenario: Callers distinguish not-found from persist-failed
- **WHEN** an add, edit, delete, pause, resume, or completion fails to persist
- **THEN** callers receive a typed persist-failed result and MUST NOT announce the mutation as saved

#### Scenario: Resume save fails
- **WHEN** the user resumes an existing Plan task and marking it in progress fails to persist
- **THEN** the agent does not run, the user hears that the resume was not saved, and the Telegram resend guard stays intact

#### Scenario: New task save fails
- **WHEN** a new user task cannot be saved to the plan
- **THEN** the run still starts with its own ephemeral id, overlay, and in-memory resend guard, after the prior run is settled, and the user hears once that the plan was not saved

#### Scenario: Failed delete keeps the live run
- **WHEN** deleting the active Plan task fails to persist
- **THEN** the row stays and the live tracker is not cleared

#### Scenario: Interrupted in-progress task is resumable
- **WHEN** a Plan row is IN_PROGRESS and no live tracker owns that id
- **THEN** the task can be resumed and is not claimed as a saved pause

#### Scenario: Completion save fails while a resend guard is active
- **WHEN** marking a task completed fails to persist
- **THEN** the in-memory Telegram resend guard for that task is not cleared and the user is told the action was done but the plan mark was not saved

#### Scenario: Plan notice does not cut off the answer
- **WHEN** a turn finishes with both an answer and a Plan notice
- **THEN** the answer is spoken first and completes, and the notice follows in the same utterance

#### Scenario: Confirmation question stays last after a Plan notice
- **WHEN** a confirmation or clarification turn also has a Plan notice
- **THEN** the notice is spoken first and the question is the last thing spoken

#### Scenario: Resume merges a newer in-memory resend guard
- **WHEN** an unconfirmed Telegram send was kept in memory after a failed save and the task is later resumed successfully
- **THEN** the in-memory entry stays blocked and is written in the same commit as the status change

#### Scenario: Verified send is not restored from a stale backup copy
- **WHEN** a send was verified in memory but the disk copy is stale and the task is resumed
- **THEN** the verified entry does not return and is not blocked again

#### Scenario: Unsaved run saves at most one Plan row
- **WHEN** an ephemeral run is paused, settled, or re-armed more than once
- **THEN** later saves update the same row and the plan contains exactly one matching task

#### Scenario: Plan buttons follow the live tracker
- **WHEN** a task is IN_PROGRESS and the tracker starts or stops
- **THEN** Resume and Stop follow the live run, including after a failed pause save

#### Scenario: Startup syncs a missing or stale backup
- **WHEN** the primary loads as valid and the backup is missing or different
- **THEN** the backup is refreshed to the primary without changing visible tasks or load health

#### Scenario: Opening Plan retries a startup I/O error
- **WHEN** startup reported an I/O error and the user opens the Plan screen
- **THEN** the store retries the read off the main thread and publishes the recovered tasks

#### Scenario: Deleted Plan id is not reported as a save error
- **WHEN** resume is requested for a Plan id that no longer exists
- **THEN** the user is told the task was not found

#### Scenario: Restart after both backup refresh and cleanup fail
- **WHEN** a delete commits, both backup refresh and stale backup removal fail, and the primary is corrupt at restart
- **THEN** the store MUST reject the stale backup and MUST NOT restore the deleted task or its unconfirmed sends

#### Scenario: Voice tools after a transient load error
- **WHEN** voice listing or resume is requested after an I/O error
- **THEN** the store MUST retry loading and report a read failure if the plan remains unavailable

#### Scenario: Resume by matching an interrupted instruction
- **WHEN** a new instruction matches an interrupted row and the resume write fails
- **THEN** the agent MUST remain stopped and the in-memory resend guard MUST remain intact
