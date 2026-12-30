# Spec Delta

## ADDED Requirements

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
