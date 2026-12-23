## ADDED Requirements

### Requirement: Prefer System API And MCP Over UI Clicks
When a working native System API tool, AppFunctions tool, or an enabled MCP tool can fulfill the user request (contacts, calls, SMS, calendar, media, AppFunctions, remote task managers such as Singularity), the agent SHALL call that tool directly instead of driving the app UI via `open_app` / `read_screen` / `ui_action`.

#### Scenario: Prompt documents API/MCP priority
- **WHEN** the system prompt is built for RU or EN
- **THEN** it instructs the model to prefer System API, AppFunctions (`list_app_functions`, `execute_app_function`), and MCP tools over UI clicks when available

### Requirement: send_sms Channel Policy
`send_sms` SHALL be SAFE. The agent SHALL call it when the user explicitly asks to send SMS, or when SMS is the resolved default channel; otherwise it SHALL ask which channel to use when no default is set.

#### Scenario: Explicit SMS request uses send_sms
- **WHEN** the user says «отправь СМС …» / “send an SMS …”
- **THEN** the model is instructed to call `send_sms` without asking for another channel

## MODIFIED Requirements

### Requirement: Sensitive Tools Require Confirmation
Sensitive tools such as `send_telegram_message` (per historical wording), `forget_fact`, `delete_plan_task`, `delete_calendar_event`, and other destructive deletes SHALL enter a pending confirmation state and SHALL execute only after an explicit confirm utterance/action. Runtime may treat explicitly named Telegram text sends as SAFE per project rules; destructive deletes remain sensitive.

#### Scenario: Telegram send awaits then executes
- **WHEN** the LLM calls `send_telegram_message`
- **THEN** the turn awaits confirmation, and only after «подтверждаю» (or equivalent) the send tool runs

#### Scenario: Incomplete send is honest
- **WHEN** confirmation is given but the tool reports Telegram was only opened / send not confirmed
- **THEN** the assistant reply does not prefix a false «Готово:» / «Сообщение отправлено»

#### Scenario: delete_calendar_event awaits then executes
- **WHEN** the LLM calls `delete_calendar_event`
- **THEN** the turn awaits confirmation, and only after «подтверждаю» / “confirm” the delete runs
