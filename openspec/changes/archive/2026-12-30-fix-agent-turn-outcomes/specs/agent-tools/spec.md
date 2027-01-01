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

#### Scenario: Failures are keyed by action identity
- **WHEN** `send_telegram_message` to one recipient fails and the same tool later succeeds for a different recipient, or a failed tap target is followed by an unrelated successful tap
- **THEN** the first failure stays unresolved and the turn is not Completed

#### Scenario: Same-action retry or verified recovery may complete
- **WHEN** the same action identity later succeeds (including a rephrased retry to the same recipient or the same UI target reached by another node), or a verified goal clears a screen handoff
- **THEN** the turn MAY be Completed only if no other unresolved failure remains

#### Scenario: Passive tools clear only their own failure
- **WHEN** a transient `read_screen` or `wait_for` error is followed by a successful call of the same tool, or a wait times out but the primary goal is later verified
- **THEN** that observation failure does not keep the turn from Completing; a requested answer such as weather that never succeeds still fails

#### Scenario: Screen handoff needs goal evidence
- **WHEN** a tool returns a deliberate screen handoff such as «продолжи через ui_action» and later UI steps run
- **THEN** the turn Completes only when structured `GoalAchieved` evidence arrives for the same identity (for Telegram: recipient verified by the gate, Send through the guarded path, send confirmed) without a second `send_telegram_message` adapter call; an arbitrary `ui_action` success alone is not enough

#### Scenario: UI node ids resolve to stable element identity
- **WHEN** a `ui_action` miss uses a distilled `node` id and a later successful tap targets the same element under a new id
- **THEN** both calls share the same action identity derived from the screen snapshot (label / resource id / role), and an intermediate miss may settle when the turn's goal is verified without an unrelated tap clearing it

#### Scenario: State-changing tools keep per-target identity
- **WHEN** a state-changing tool such as `send_sms` fails for one recipient and later succeeds for another, or a new state-changing tool is registered
- **THEN** failures stay keyed by normalized schema parameters (or an args fingerprint), never the bare tool name, and a regression test fails if a new state-changing tool has no identity rule

#### Scenario: Resume after unconfirmed send does not blind-resend
- **WHEN** an unconfirmed Telegram send (adapter or guarded UI Send without confirm) leaves the Plan entry PAUSED and the user resumes (Plan UI or «продолжи») with a scripted second `send_telegram_message` or guarded Send click for the same chat and text
- **THEN** the send is blocked until the target chat is open per recipient verification with the text absent (unlock), the outgoing message is tied to this send via count growth or timestamp correlation (treated as done), the user is asked when ambiguous or the text is visible but untied (only while resuming that send), or the user explicitly asks to send again; pending sends are keyed by Plan entry id so completing or deleting one does not clear another, and each row's snapshot (including before-count and send start time) survives process restart

#### Scenario: Unconfirmed send evidence rejects stale or unrelated matches
- **WHEN** the target chat shows an old identical label, an incoming identical label, or a longer label that merely contains the pending text, without count growth or timestamp correlation to this send
- **THEN** the guard does not treat it as AlreadySent; on resume it asks the user, and otherwise leaves the send blocked without unlocking a resend

#### Scenario: AskUser does not interrupt unrelated Telegram navigation
- **WHEN** a pending unconfirmed send exists and `read_screen` runs on Telegram while the turn is not resuming that send (chat list, another chat, or a new task)
- **THEN** the normal screen result is returned; AskUser / NeedsClarification is reserved for the resume of that send

#### Scenario: Ordinary success does not erase failed taps
- **WHEN** a `ui_action` miss is followed by a successful `read_screen`, `open_app`, `set_volume`, or `get_current_time`, or a second goal succeeds while the first still has a miss
- **THEN** the turn stays Failed; only evidence for the goal that owned the miss may settle it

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

#### Scenario: Voice resume after process restart
- **WHEN** a paused task with an unconfirmed Telegram send is resumed by voice after restart
- **THEN** the adapter and UI Send MUST restore the same protection as a Plan resume and a plain completion reply MUST leave the task paused until verification

#### Scenario: Independent retry authorizations
- **WHEN** two Plan rows have pending sends and the user answers a retry clarification or the screen is checked for one row
- **THEN** only that row MAY be unlocked and unrelated or negated requests MUST NOT authorize a resend

#### Scenario: Queued send after a verified screen read
- **WHEN** a Telegram screen read confirms delivery and the same turn requests the same message for that Plan row and recipient
- **THEN** Vox MUST reuse the verified result without invoking the adapter again
