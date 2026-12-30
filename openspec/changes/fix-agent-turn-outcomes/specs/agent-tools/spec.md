# Spec Delta

## ADDED Requirements

### Requirement: Explicit turn outcomes

Vox SHALL use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.

#### Scenario: A confirmed tool returns an error or its goal cannot be verified
- **WHEN** a confirmed tool returns an error or its goal cannot be verified
- **THEN** the run remains recoverable, no completion is announced and no successful recipe is saved

#### Scenario: The user rejects a pending action
- **WHEN** the user rejects a pending action
- **THEN** the turn reports cancellation and neither executes the tool nor marks its Plan entry completed

#### Scenario: A failed action is not cleared by a later passive or unrelated tool
- **WHEN** an action fails or its goal is unverified and a later `read_screen`, `update_progress`, wait, or unrelated successful tool runs in the same turn
- **THEN** the turn is not Completed, Plan is not marked completed and no successful recipe is saved

#### Scenario: Same-action retry or verified recovery may complete
- **WHEN** the same action later succeeds, or a missed `ui_action` is recovered by a later successful `ui_action`
- **THEN** the turn MAY be Completed only if no other unresolved failure remains

#### Scenario: Step-budget continuation keeps unresolved failures
- **WHEN** a turn exhausts its step budget with an unresolved tool failure and the user continues
- **THEN** the continued run still cannot be Completed until that failure is cleared by the same action or a verified recovery

#### Scenario: Continuation re-arms the same Plan entry
- **WHEN** a turn is Exhausted and the user affirms continuation, then the continued turn Completes
- **THEN** the same Plan entry becomes IN_PROGRESS during the continuation and COMPLETED at the end, with no duplicate Plan row

#### Scenario: Declining continuation leaves Plan paused
- **WHEN** the user declines a step-budget continuation
- **THEN** the Plan entry stays PAUSED

#### Scenario: Clarifying question waits for input
- **WHEN** the assistant asks for missing information such as «Кому написать?», or Telegram reports an ambiguous or missing recipient
- **THEN** the turn is NeedsInput, Plan is neither completed nor failed, and the yes/no confirmation prompt is not shown

#### Scenario: Confirmation after pause re-arms the same Plan entry
- **WHEN** a turn is waiting for confirmation, the run is paused or dismissed, and the user then confirms
- **THEN** the same Plan entry becomes IN_PROGRESS and the final outcome can complete it, with no duplicate Plan row

#### Scenario: Ordinary chat question still finishes
- **WHEN** a chat reply ends with a polite question such as «Чем помочь?»
- **THEN** the turn Completes normally
