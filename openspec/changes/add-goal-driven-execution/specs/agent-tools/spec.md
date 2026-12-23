## ADDED Requirements

### Requirement: Explicit Goal And Completion Criteria
For multi-step device-action turns the agent SHALL maintain a structured progress state (goal, completion criteria, concise done/remaining steps) via `update_progress` / `TaskProgressTracker`, and the system prompt SHALL expose only the current compact progress block so the model knows what remains to verify.

#### Scenario: Progress appears in prompt
- **WHEN** the agent calls `update_progress` with a goal and completion criteria
- **THEN** subsequent LLM requests in that turn include a concise progress block with that goal and criteria

### Requirement: Stale Screen Snapshot Compaction
Whenever a new `read_screen` tool result is appended in the ReAct loop, the orchestrator SHALL replace every earlier `read_screen` tool message content in that turn’s history with a one-line stale placeholder, keeping ONLY the latest snapshot verbatim.

#### Scenario: Only latest read_screen stays full
- **WHEN** the agent calls `read_screen` three times in one turn
- **THEN** the first two tool messages are one-line stale summaries and the third retains the full snapshot

### Requirement: Hundred Step Budget With Continuation
The default ReAct step budget SHALL be 100 (overridable in tests). Reaching the budget without verified completion SHALL NOT record ActionMemory success and SHALL NOT mark the plan task COMPLETED; the assistant SHALL ask the user (RU/EN) whether to continue for another 100 steps and SHALL resume with +100 only on an affirmative reply.

#### Scenario: Exhaustion asks to continue
- **WHEN** the loop hits the step limit without a final completion
- **THEN** ActionMemory is not saved as success, the reply asks to continue +100, and a «да» / «continue» reply extends the budget and resumes

#### Scenario: Decline clears continuation
- **WHEN** the user declines or sends an unrelated new request after a budget prompt
- **THEN** pending continuation state is cleared and the new request is handled normally

### Requirement: Stall Detector Stops Loops Honestly
`StallDetector` SHALL stop the ReAct loop early when the same tool call (name + normalized args) repeats 3 times in a row, OR when 4 consecutive `ui_action` steps leave the screen fingerprint unchanged / keep failing. The turn SHALL NOT save ActionMemory success; the final reply SHALL state that the goal was not completed, which step stalled, and a likely cause.

#### Scenario: Three identical calls stop early
- **WHEN** the agent issues the identical tool call three times consecutively
- **THEN** the loop stops before burning the full budget, ActionMemory is not saved as success, and the reply reports failure with a likely cause

### Requirement: Native Compose Email Tool
The registry SHALL expose safe `compose_email(to, subject?, body?)` that launches `Intent.ACTION_SENDTO` with a `mailto:` URI, `EXTRA_EMAIL`, optional subject/body extras, `FLAG_ACTIVITY_NEW_TASK`, targeting the configured mail default package when resolvable.

#### Scenario: compose_email builds mailto intent
- **WHEN** `compose_email` is called with to/subject/body and a mail default package
- **THEN** the launched intent is `ACTION_SENDTO` `mailto:` with the extras and preferred package when resolvable

### Requirement: Screen-First Follow-Ups And Mail Preference
System prompts (RU+EN) SHALL prefer `compose_email` for composing/sending email, and SHALL require `read_screen` first for on-screen follow-ups («отправь», «нажми Отправить», «продолжи») without re-launching `open_app` when that app is already visible.

#### Scenario: Prompt prefers compose_email and screen-first follow-up
- **WHEN** the RU or EN system prompt is built
- **THEN** it instructs preferring `compose_email` for mail and calling `read_screen` first for follow-ups on the current screen
