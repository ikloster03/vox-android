## ADDED Requirements

### Requirement: Deterministic local time answers
Pure time/date questions (e.g. «который час», «сколько сейчас времени», «what time is it») SHALL be answered via the local `get_current_time` tool (or an equivalent local clock formatter) without waiting on a cloud or on-device LLM completion. Alarm/timer setup requests MUST continue to use `set_alarm` / `set_timer` and MUST NOT take this fast path. The system prompt MAY still inject a fresh «Сейчас: …» clock line on other turns.

#### Scenario: Time question answers in under one second locally
- **WHEN** the user asks «Сколько сейчас времени» (or an equivalent pure time/date question)
- **THEN** the orchestrator returns a natural-language local time answer from `get_current_time` / `CurrentTimeFormatter` without requiring a successful `llm.complete` call

#### Scenario: Alarm request is not short-circuited
- **WHEN** the user asks to set an alarm or timer
- **THEN** the time fast-path is not used and the normal tool path (`set_alarm` / `set_timer`) remains available

### Requirement: Never surface raw tool-result JSON as the final reply
The agent MUST NOT save or speak raw tool-result JSON (including post-action payloads with `"message"` / `"screen"`, bare `[]`, or concatenations like `{"message":"Открыл…","screen":[]} []`) as the final assistant message. When the LLM returns empty or JSON-only content after tools, the orchestrator MUST emit a concise human-readable explanation (preferring the payload `message` field) or a safe done/failure phrase — never the raw JSON.

#### Scenario: Empty LLM after open_url + empty read_screen
- **WHEN** tools produced `{"message":"Открыл …","screen":[]}` and `[]` and the next LLM content is blank or echoes that JSON
- **THEN** `assistantText` is a human sentence (e.g. the open message or a clear A11y/unavailable explanation) and MUST NOT contain raw `"screen"` JSON dumps or a bare `[]`

#### Scenario: Chat history stays clean
- **WHEN** such a turn is persisted to chat memory
- **THEN** the stored assistant text does not contain the raw tool-result JSON object

## MODIFIED Requirements

### Requirement: Safe Tools Execute Immediately
Safe tools (`call_contact`, `create_note`, `get_weather`, `get_current_time`, `open_app`, `ui_action`, `read_screen`, `open_url`, `wait_for`, …) SHALL execute without a confirmation gate. `get_current_time` MUST remain a local, non-UI, non-hanging SAFE tool.

#### Scenario: call_contact without confirmation
- **WHEN** the LLM calls `call_contact`
- **THEN** the tool runs in the same turn and `awaitingConfirmation` is false

#### Scenario: get_current_time is local
- **WHEN** `get_current_time` executes
- **THEN** it returns the current local date/time/timezone string without opening apps or calling Accessibility
