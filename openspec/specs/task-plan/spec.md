# task-plan Specification

## Purpose

Persistent Plan task store, Plan UI, and voice tools for pause/resume of multi-step automations.

## Requirements

### Requirement: Persistent Plan task store
The app SHALL persist plan tasks locally (JSON under app files) as `StateFlow<List<PlanTask>>` with `id`, `title`, `details`/`instruction`, `status` (`PLANNED`, `IN_PROGRESS`, `PAUSED`, `COMPLETED`, `CANCELLED`), optional `lastCompletedStep`/`scheduledNote`, and timestamps. Resume MUST reuse the same `id` without duplicates or `interrupted_by_new_task`/`superseded_by_ui_resume` leftovers; step context MUST live in `lastCompletedStep`, not nested «Уже сделано ранее» blocks in `details`.

#### Scenario: Pause persists last step
- **WHEN** an active automation is paused
- **THEN** a Plan task is stored with status `PAUSED`, the original instruction, and `lastCompletedStep` set to the human description of the last finished step

#### Scenario: Resume updates status without duplicate
- **WHEN** the user resumes a paused task from Plan UI or voice
- **THEN** that same task id becomes `IN_PROGRESS` (and `COMPLETED` on success) with no second task created for the same resume

#### Scenario: Resume does not nest prior-step text in details
- **WHEN** the user resumes the same paused task more than once
- **THEN** `details` stays free of stacked «Уже сделано ранее» paragraphs and prior progress is read from `lastCompletedStep`

#### Scenario: Cancelled status is persisted
- **WHEN** a Plan task is marked `CANCELLED` after an explicit overlay stop
- **THEN** the store retains `CANCELLED` across process restarts and the task is not treated as open/resumable

### Requirement: Plan screen UI
The Plan root SHALL list only open tasks as compact ≤2-line rows; completed tasks go behind a «Выполненные · N» link. Add MUST be a bottom-end FAB that opens `VoxQuickAddSheet` for create. Row tap opens a full-screen editor. Delete MUST be an icon on every status with confirmation; deleting an active/paused run MUST cancel the agent turn and clear the overlay. Controls MUST use `MaterialTheme.colorScheme`, TalkBack descriptions, and ≥48.dp targets.

#### Scenario: Root list excludes completed cards
- **WHEN** the Plan root has both open and completed tasks
- **THEN** only open tasks appear as list rows and completed tasks are reachable only via the «Выполненные» link

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a task
- **THEN** a confirmation dialog is shown and the task is removed only after confirm

#### Scenario: Delete active run clears overlay
- **WHEN** the user confirms delete on an `IN_PROGRESS` or `PAUSED` task tied to the current run
- **THEN** the agent turn is cancelled, the overlay is detached, and the task is removed from the store

#### Scenario: Tap opens editor screen
- **WHEN** the user taps an open task row
- **THEN** a dedicated editor screen opens with Back, editable fields, and task actions (no modal dialog over the list)

#### Scenario: FAB opens Quick-Add create
- **WHEN** the user activates the Plan add FAB
- **THEN** `VoxQuickAddSheet` opens for create and a successful submit adds a `PLANNED` task without navigating to the full-screen create editor

#### Scenario: Delete button usable on paused card
- **WHEN** a PAUSED task shows Resume, Edit, and Delete
- **THEN** Delete remains at least 48.dp tall/wide enough to activate and is not compressed to a vertical sliver

#### Scenario: Optional play stop stays compact
- **WHEN** optional Play/Stop icons appear beside delete on an open task row
- **THEN** the row stays within two text lines and touch targets remain ≥48.dp

### Requirement: Plan voice tools
`ToolRegistry` SHALL expose: `list_plan_tasks` (SAFE), `add_plan_task` (SAFE), `edit_plan_task` (SAFE), `delete_plan_task` (SENSITIVE — confirmation required), `pause_current_task` (SAFE), `get_last_action` (SAFE), `resume_plan_task` (SAFE). The system prompt MUST describe these tools and how to answer pause / last-step / resume / plan CRUD requests. Tool results MUST be honest (no claiming delete/add without a successful store write).

#### Scenario: Delete is sensitive
- **WHEN** the model calls `delete_plan_task`
- **THEN** ConfirmationGuard awaits voice/button confirmation before deleting

#### Scenario: List returns paused and future tasks
- **WHEN** the model calls `list_plan_tasks`
- **THEN** the tool output includes future and paused tasks with last completed step when present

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

### Requirement: Plan completed page
The app SHALL provide a Completed Plan page with Back, listing `COMPLETED` tasks in the same compact ≤2-line row format with delete icon and tap-to-edit. System Back and the toolbar Back MUST return to the Plan root.

#### Scenario: Completed page lists only done tasks
- **WHEN** the user opens «Выполненные»
- **THEN** only `COMPLETED` tasks are shown in compact rows

### Requirement: Plan task editor page
Editing an existing Plan task SHALL use a full-screen page (Back + title) with title/details/(optional) note fields, Save, Delete-with-confirmation, and Resume/Stop when applicable. Creating from the FAB MUST use `VoxQuickAddSheet` (full-screen create route MAY remain for deep links). Back from the editor MUST return to the previous Plan list (root or Completed).

#### Scenario: FAB creates via editor page
- **WHEN** the user activates the Plan add FAB
- **THEN** Quick-Add opens for create and submitting a non-blank title adds a `PLANNED` task

#### Scenario: Edit still uses editor page
- **WHEN** the user opens an existing plan task from the list
- **THEN** the full-screen editor page opens with editable fields

### Requirement: Plan voice tools resume reuse
`resume_plan_task` SHALL mark the resolved task `IN_PROGRESS` and continue that `planTaskId` without inserting a new Plan row for the resume itself.

#### Scenario: Voice resume reuses id
- **WHEN** the model calls `resume_plan_task` for a paused task
- **THEN** the repository still contains a single row for that id in `IN_PROGRESS`

### Requirement: Recover orphaned IN_PROGRESS Plan tasks on startup
When the Plan store loads (app process start / `PlanRepository` initialization), any task still marked `IN_PROGRESS` from a previous dead or crashed process MUST be rewritten to `PAUSED` with a clear human note that the run was interrupted by a restart or crash. Orphaned «Активна» rows MUST NOT remain permanently active after process death.

#### Scenario: Leftover Active task becomes paused
- **WHEN** `plan_tasks.json` contains a task with status `IN_PROGRESS` and the app starts a new process
- **THEN** that task is persisted as `PAUSED` with a note indicating interruption by crash/restart, and the Plan UI no longer shows it as permanently «Активна» without a live run

#### Scenario: Healthy in-session IN_PROGRESS is unchanged until interrupt
- **WHEN** a live agent turn marks a task `IN_PROGRESS` during the same process lifetime
- **THEN** recovery does not rewrite that in-memory active run until the process dies or an explicit pause/fail/complete path runs

### Requirement: Successful local time marks Plan COMPLETED
When a Plan task was created for a pure time/date instruction and the local time fast-path answers successfully (`error == null`, not stalled, not step-budget exhausted), the system SHALL mark that Plan task `COMPLETED` (visible under «Выполненные») and MUST NOT leave it `PAUSED` with reason `agent_error` / «Не удалось: agent_error».

#### Scenario: Time question lands in Выполненные
- **WHEN** the user asks «Скажи сколько сейчас времени» or «Какой сегодня день недели» and TTS speaks the correct local answer
- **THEN** Plan status for that task is `COMPLETED`, not `PAUSED`

#### Scenario: ActionMemory skips recipe but success=true
- **WHEN** the same successful time turn finishes with no UI automation steps
- **THEN** ActionMemory may skip recipe persistence (no UI steps) while recording turn success as true — not `success=false` from a false incomplete flag

### Requirement: Explicit overlay stop marks Plan CANCELLED
When the user stops an active automation via the overlay Stop button, the system SHALL persist the related Plan task as `CANCELLED` (not `IN_PROGRESS`). `CANCELLED` tasks MUST NOT appear as open/resumable rows; they MAY appear with completed/closed tasks under a cancelled status label. Auto-pause and voice pause remain `PAUSED` and resumable — only explicit overlay Stop (and equivalent full-cancel paths that opt into cancel) use `CANCELLED`.

#### Scenario: Overlay stop writes CANCELLED
- **WHEN** the overlay Stop button cancels a RUNNING run tied to a Plan task
- **THEN** that task's status becomes `CANCELLED` and it is no longer listed among open Plan tasks

#### Scenario: Auto-pause still uses PAUSED
- **WHEN** the user taps the underlying app (user intervention) during RUNNING
- **THEN** the Plan task remains `PAUSED` (not `CANCELLED`) so resume still works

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

### Requirement: Stable Plan mutation targets

Vox SHALL bind Plan edits, deletion, and labeled resume to a uniquely selected
task and SHALL confirm deletion against that identity.

#### Scenario: «купить» matches two tasks
- **WHEN** «купить» matches two tasks
- **THEN** Vox offers distinguishable options and leaves both tasks untouched

#### Scenario: A confirmed task disappears and another task inherits its title
- **WHEN** a confirmed task disappears and another task inherits its title
- **THEN** the replacement is untouched and the user is told to select again

### Requirement: Exact-id Plan mutations with typed lookup

Plan mutations SHALL accept an exact task id only. Fuzzy matching SHALL be a
separate read-only lookup that returns unique, ambiguous (with candidates), not
found, or store unreadable — never a silent first match.

#### Scenario: Ambiguous label does not mutate
- **WHEN** a spoken label matches more than one Plan task
- **THEN** lookup returns ambiguous candidates and no edit or delete commits

### Requirement: Current command row is not a fuzzy target

Title and details matching for edit, delete, and labeled resume SHALL exclude
the current run’s Plan row. An exact id MAY still address that row. At each
matching level Vox SHALL prefer unfinished tasks and SHALL use finished tasks
only when no unfinished task matches that level.

#### Scenario: Voice delete with one real match ignores the command row
- **WHEN** the user says «удали молоко» and the only real match is «Купить молоко»
- **THEN** Vox asks to confirm deleting «Купить молоко», not the in-progress command row

#### Scenario: Finished command rows do not shadow an open task
- **WHEN** a completed «удали молоко» row and an open «Купить молоко» both match «молоко»
- **THEN** lookup resolves to the unfinished open task

### Requirement: Live pending Plan choice

After an ambiguous Plan lookup, the live session SHALL keep the original
request, tool, original arguments, and ordered candidate ids until the choice
is used, cancelled, the session closes, or an unrelated new request arrives.
A clear ordinal or number SHALL be resolved in code. A delete choice SHALL
still ask for confirmation. Candidate ids SHALL NOT be stored in chat history
or shown in the UI. An unrelated reply SHALL NOT select a task.

#### Scenario: Choose by number then confirm delete
- **WHEN** Vox listed two «купить» tasks and the user says «2» then «подтверждаю»
- **THEN** only the second listed task is deleted

#### Scenario: Unrelated reply does not select
- **WHEN** Vox is waiting for a Plan choice and the user asks for the weather
- **THEN** neither matching task is edited or deleted

### Requirement: Free-text Plan choice matching

A free-text clarification reply SHALL be matched in order with explicit
tokenisation (no JVM word-boundary regex): exact full title first (before
negation or bare yes), then verb-form command title, then whole-word phrase on
title/details, then full status label. One unique match SHALL select; several
matches or doubt SHALL ask again.

#### Scenario: Title reply selects the matching Plan task
- **WHEN** Vox listed «Позвони маме» and «Позвони папе» and the user says «позвони маме»
- **THEN** Vox selects that task and does not start a phone call

#### Scenario: Exact negated title selects
- **WHEN** Vox listed «Не забыть позвонить врачу» and the user repeats that
  exact title
- **THEN** Vox selects that task and does not start a phone call

#### Scenario: Bare «да» does not pick a substring title
- **WHEN** Vox listed «Продать шкаф» and «Купить шкаф» and the user says «да»
- **THEN** Vox asks again and changes neither task

#### Scenario: Exact short title beats longer title
- **WHEN** Vox listed «Молоко» and «Купить молоко» and the user says «молоко»
- **THEN** only «Молоко» is chosen

### Requirement: Pending Plan choice verb forms and negation

While Plan choices are pending, a command-led reply whose first content word is
the same verb family as an offered title (explicit imperative/infinitive map,
not loose stems) SHALL select on unique exact rest or ask again — it SHALL NOT
fall through to a new request (including SAFE `call_contact`). A command with
no verb-form overlap MAY start a new request. Non-exact negation and bare
yes/ok SHALL ask again and SHALL NOT become a new request.

#### Scenario: Verb-form reply selects infinitive title
- **WHEN** Vox listed «Позвонить маме» and «Позвонить папе» and the user says «позвони маме»
- **THEN** Vox selects that task, does not drop the pending choice, and does
  not start a phone call

#### Scenario: Unrelated open command stays a new request
- **WHEN** Vox listed call-Plan titles and the user says «открой калькулятор»
- **THEN** neither Plan task is mutated and the reply is treated as a new request

#### Scenario: Negation does not select
- **WHEN** Vox is waiting for a Plan choice and the user says «не молоко» or
  «не позвонить маме» (not an exact offered title)
- **THEN** Vox asks again, no offered task is mutated, and the reply is not
  treated as a new request

### Requirement: Clarification cancel is whole-phrase only

Clarification cancel SHALL accept only a whole-phrase refusal. The #83 yes/no
confirmation matcher SHALL NOT cancel clarifications on embedded «нет» / «стоп».

#### Scenario: Clarification cancel ignores embedded «нет»
- **WHEN** Vox asked «Что написать?» and the user says «у меня нет времени»
- **THEN** the clarification is not cancelled and the text is treated as the answer

### Requirement: Clarification context survives prompt refresh

The main system prompt SHALL stay first. Clarification context SHALL be a
separate system message that `ensureSystemPrompt` and `refreshSystemPrompt`
do not overwrite, so ids and original tool arguments survive each ReAct step.

#### Scenario: Free-text edit keeps new title in the LLM request
- **WHEN** the user answers an edit clarification with free text that needs the model
- **THEN** the request has the main prompt first and a separate clarification
  message that still carries the new title and candidate ids

### Requirement: Chosen resume continues ReAct

A chosen `resume_plan_task` SHALL only arm the selected task and SHALL continue
the ReAct loop with that task’s instructions. COMPLETED SHALL apply only after
a successful loop finish; a failed loop SHALL leave the task PAUSED.

#### Scenario: Chosen resume continues work
- **WHEN** the user chooses a paused task to resume
- **THEN** that task becomes IN_PROGRESS, the ReAct loop continues with its
  instructions, and COMPLETED is applied only after a successful loop finish

### Requirement: Chosen edit continues ReAct

A chosen successful edit SHALL continue the ReAct loop so later tools skipped
by the clarification can still run. The turn outcome SHALL come from that loop.
Earlier unresolved failures in the same request SHALL remain in the ledger.

#### Scenario: Compound edit then timer
- **WHEN** the original request was to rename and set a timer, edit asked which
  task, and the user chose one
- **THEN** the edit applies and the timer still runs in the continued loop

#### Scenario: Earlier failure survives a chosen edit
- **WHEN** a tool failed earlier in the same request and the user then chose an edit target
- **THEN** the edit may apply but the turn remains Failed

### Requirement: Chosen edit failures are typed

A chosen edit SHALL derive this call’s failure from the typed tool result of
this exact call (exact ledger action key for rewritten arguments) — not from
substring tool-name matching, stripping `error:` strings, or clearing the
whole ledger. Nothing SHALL be marked COMPLETED and no recipe SHALL be learned.

#### Scenario: Failed chosen edit is not success
- **WHEN** a chosen edit cannot find the task, cannot save, or cannot read the store
- **THEN** the turn is Failed, nothing is marked COMPLETED, and speech stays honest

#### Scenario: Same-tool earlier failure does not smear a chosen Ok
- **WHEN** an earlier `edit_plan_task` failed on a different target in the same
  request and the user then chose an edit that succeeds
- **THEN** the chosen edit is saved, speech does not describe that edit as
  failed, earlier failure stays in the ledger, and the overall request remains
  not Completed

### Requirement: Spoken Plan options stay short and dated when needed

Vox SHALL read at most five options, say how many more remain, and ask the
user to narrow the request. Options SHALL include the date when the same
clock time would otherwise make tasks from different days indistinguishable.
Details snippets SHALL stay short. Spoken copy SHALL follow the app locale.

#### Scenario: More than five matches
- **WHEN** a label matches six Plan tasks
- **THEN** Vox speaks five options and asks the user to narrow the request

### Requirement: Consent-bound Plan deletion

Deletion confirmation (voice and UI) SHALL name the resolved task and carry
the selected id plus displayed title/details. The UI dialog SHALL capture that
snapshot when it opens. Under the lock Vox SHALL recheck id, title, and
details, otherwise change nothing and ask to select again. Status-only or
timestamp updates SHALL NOT count as a material change.

#### Scenario: Rename between prompt and yes is stale
- **WHEN** the user confirms delete after the target title was renamed
- **THEN** Vox changes nothing and asks the user to select again

#### Scenario: Status-only change still deletes
- **WHEN** only the Plan status changed between prompt and yes
- **THEN** Vox deletes the consented id

### Requirement: Ambiguous labeled resume asks

An ambiguous label for `resume_plan_task` SHALL ask for clarification instead of
resuming the wrong task. Resume without a label (latest paused) SHALL stay
unchanged. Ambiguous, stale, and not-found results MUST NOT be reported or
stored as a completed turn and MUST NOT create a second Plan entry or a learned
recipe.

#### Scenario: Ambiguous resume asks instead of guessing
- **WHEN** the model calls `resume_plan_task` with a label that matches more than one resumable task
- **THEN** Vox asks for clarification, resumes nothing, and leaves every matching task unchanged

#### Scenario: Resume without a label keeps latest paused
- **WHEN** the model calls `resume_plan_task` without `id_or_title`
- **THEN** Vox resumes the latest paused task as before

### Requirement: Constrained Plan clarification

An unresolved free-text Plan choice SHALL allow the model to propose only one
shown id for the pending operation. Vox SHALL execute the original arguments
with that id and retain the choice if the response is invalid.

#### Scenario: Another operation or target is proposed
- **WHEN** the model proposes an unlisted id, conflicting ids, another tool or a batch
- **THEN** Vox repeats the question and executes no tool

#### Scenario: The model changes the requested new title
- **WHEN** the model selects a shown id but supplies a different edit payload
- **THEN** only the original edit payload is applied to the selected id

#### Scenario: A selected UUID disappears before execution
- **WHEN** the chosen UUID no longer exists and another task mentions it
- **THEN** Vox reports a missing task and leaves the other row unchanged

#### Scenario: Invalid position or unrelated question
- **WHEN** the user names an unavailable or conflicting position
- **THEN** Vox asks again without delegating the position to the model

#### Scenario: Confirm deletion of similar tasks
- **WHEN** a selected task has details distinct from its title
- **THEN** the voice and UI confirmations include the title and a bounded detail snippet

### Requirement: Legal Plan execution transitions

Vox SHALL enforce one legal transition per run event and preserve stable Plan identity across pause, restart and resume.

#### Scenario: A prior run reports success after cancellation or a newer resume
- **WHEN** a prior run reports success after cancellation or a newer resume
- **THEN** the stale event cannot complete the current task or resurrect the cancelled run

#### Scenario: The process restarts during execution and the user resumes
- **WHEN** the process restarts during execution and the user resumes
- **THEN** the same task is paused then resumed with its original instruction and one copy of step context

### Requirement: Plan presentation consistency

Vox SHALL render authoritative Plan transitions consistently across the list, editor and completed view without replaying commands.

#### Scenario: A voice command pauses an execution while its editor is visible
- **WHEN** a voice command pauses an execution while its editor is visible
- **THEN** the list and editor show the same paused ID and last step after navigation

#### Scenario: A user confirms deletion of an active run and returns to the list
- **WHEN** a user confirms deletion of an active run and returns to the list
- **THEN** execution stops once, the overlay disappears and the row no longer contributes to counts
