## ADDED Requirements

### Requirement: Strip Orphaned User Turns From LLM Context
When building the LLM conversation window from stored chat turns, the system SHALL omit any prior `user` turn that is not followed by a subsequent `assistant` turn. Completed `user → assistant` pairs MAY be included. The current user request is added separately by the orchestrator and SHALL be the only unanswered `user` message in the prompt. Full chat UI history MUST remain unchanged.

#### Scenario: Orphaned call request does not leak into alarm turn
- **WHEN** stored history ends with `user: Позвони моей жене` with no assistant reply, and the user later asks «Поставь будильник на 20:23»
- **THEN** `recentMessagesForLlm` does not include «Позвони моей жене», and the LLM seed contains only safe prior pairs (if any) before the current alarm request is appended

#### Scenario: Multiple consecutive orphans are all stripped
- **WHEN** stored history contains several consecutive unanswered `user` turns before the current request
- **THEN** none of those orphaned `user` turns are sent to the LLM

### Requirement: Session Recency Window For LLM Context
LLM context construction SHALL exclude turns from a stale prior session. If the gap between «now» (current request time) and the newest prior turn exceeds 15 minutes, OR a gap between consecutive prior turns exceeds 15 minutes, turns before that gap MUST NOT be included in the LLM window. Multi-turn follow-ups within 15 minutes MUST remain available as context. The Chat UI and memory dump SHALL still show the full stored history.

#### Scenario: Hours-old completed session is excluded
- **WHEN** the last stored turns are more than 15 minutes older than the current request (even if they form complete user/assistant pairs)
- **THEN** `recentMessagesForLlm` returns an empty prior window (current request still added by the orchestrator)

#### Scenario: Fresh follow-up stays in context
- **WHEN** a completed `user → assistant` pair occurred less than 15 minutes ago
- **THEN** that pair is included in the LLM context for the next request

### Requirement: Cancelled Or Failed Turns Do Not Poison Later Sessions
When a user turn is cancelled, timed out, aborted, or otherwise ends without a normal assistant reply, the system SHALL record a short assistant marker (e.g. cancelled/interrupted) OR otherwise ensure the unanswered `user` is not re-fed on the next turn. Read-time orphan stripping remains the safety net for legacy `chat_history.json` files.

#### Scenario: Cancelled call does not trigger on next command
- **WHEN** «Позвони моей жене» is cancelled before an assistant reply and the user later asks to set an alarm
- **THEN** the next LLM seed does not treat the cancelled call as an open request to execute

### Requirement: Execute Only The Latest User Message
The agent system prompt (RU and EN) SHALL instruct the model to execute only the user's latest/current message, treat earlier turns as background context, and NEVER re-execute or finish old action requests (calls, SMS, messages, alarms, deletions, etc.) from prior turns.

#### Scenario: Prompt forbids finishing stale actions
- **WHEN** the agent system prompt is built
- **THEN** it contains an explicit rule to act only on the latest user message and not resume old tool actions from history
