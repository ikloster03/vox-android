# agent-tools

ReAct agent loop, tool registry, confirmation, and anti-hallucination guards.

## Requirements

### Requirement: Safe Tools Execute Immediately
Safe tools (`call_contact`, `create_note`, `get_weather`, `get_current_time`, `open_app`, `ui_action`, `read_screen`, …) SHALL execute without a confirmation gate.

#### Scenario: call_contact without confirmation
- **WHEN** the LLM calls `call_contact`
- **THEN** the tool runs in the same turn and `awaitingConfirmation` is false

### Requirement: Sensitive Tools Require Confirmation
Sensitive tools such as `send_telegram_message` SHALL enter a pending confirmation state and SHALL execute only after an explicit confirm utterance/action.

#### Scenario: Telegram send awaits then executes
- **WHEN** the LLM calls `send_telegram_message`
- **THEN** the turn awaits confirmation, and only after «подтверждаю» (or equivalent) the send tool runs

#### Scenario: Incomplete send is honest
- **WHEN** confirmation is given but the tool reports Telegram was only opened / send not confirmed
- **THEN** the assistant reply does not prefix a false «Готово:» / «Сообщение отправлено»

### Requirement: Strip And Retry On Fake tools_used
The system SHALL strip `[tools_used: …]` / `[past_action_completed …]` from user-visible and LLM history text, and SHALL corrective-retry when the model narrates a device action with empty tools.

#### Scenario: Hallucinated call narrative triggers tool
- **WHEN** the model replies «Звоню маме» with `tools=[]`
- **THEN** the orchestrator issues a corrective reminder and obtains a real `call_contact` tool call before finishing

### Requirement: Fresh Time And Weather Tool Calls
For time questions the agent SHALL call `get_current_time` (not reuse times from chat history). For weather questions the agent SHALL call `get_weather`. If the model claims those tools are missing or answers from stale history with `tools=[]`, the orchestrator SHALL corrective-retry with a tool reminder.

#### Scenario: Time question ignores history clock
- **WHEN** the user asks «который час» and history contains an older «Сейчас 11:38»
- **THEN** the turn refreshes prompt time and obtains a real `get_current_time` tool call (via model or corrective retry)

#### Scenario: Weather missing-tool claim retries
- **WHEN** the model replies that it has no weather tool with `tools=[]` on a weather question
- **THEN** the orchestrator issues a `get_weather` reminder and retries
