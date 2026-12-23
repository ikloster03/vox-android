## ADDED Requirements

### Requirement: Detect Pseudo Tool Narration Without Tool Calls
When the model returns empty tool calls (`tools=[]`) but the assistant text contains raw UI/command narration (`click <id>`, `long_click <id>`, `open_app`, `type`/`set_text`, `scroll <id>`, or `Открыто:` / `Opened:` claiming an app open), the orchestrator SHALL treat this as a hallucination.

#### Scenario: Alarm request copied from poisoned history
- **WHEN** the user says «Поставь будильник на 16:30» and the model replies `Открыто: Часы\nclick 27\nclick 27` with `tools=[]`
- **THEN** the orchestrator does not accept the turn as success and issues a corrective tool-call reminder

### Requirement: Single Retry Then Honest Failure On Pseudo Execution
The orchestrator SHALL retry once with a system reminder that no tools ran and a real function call is required. If the model again returns empty tools with pseudo-command text, the turn MUST surface a localized failure message (RU/EN) stating that no tool was invoked, and MUST NOT mark the action as successfully completed / speak the raw `click` lines.

#### Scenario: Retry then fail closed
- **WHEN** the first and second replies both contain `click 27` with `tools=[]`
- **THEN** the user sees a localized «tool was not called» error and the step is not reported as Done

### Requirement: Sanitize Raw Commands In Chat History
Assistant turns persisted to chat history and messages loaded into the LLM context MUST NOT contain raw UI command lines (`click <id>`, `type …`, `open_app …` as plain text). Legacy poisoned assistant texts SHALL be rewritten to a short human summary when building LLM history so the user does not need to clear chat.

#### Scenario: Poisoned history no longer teaches DeepSeek
- **WHEN** `chat_history.json` already contains an assistant turn `Открыто: Часы\nclick 27`
- **THEN** `recentMessagesForLlm` returns a sanitized human summary without `click 27`

### Requirement: Native set_alarm And set_timer Tools
The tool registry SHALL expose SAFE tools `set_alarm` (hour, minute, optional message) and `set_timer` (duration seconds, optional message) backed by `AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER`. The system prompt (RU and EN) SHALL instruct the model to call these tools for alarm/timer requests via function calling and SHALL forbid imitating `click` / `Открыто` / `Opened` in plain text.

#### Scenario: Set alarm via native intent
- **WHEN** the LLM calls `set_alarm` with hour=16 and minute=30
- **THEN** the tool launches `AlarmClock.ACTION_SET_ALARM` and returns a human-readable success (or honest error)

#### Scenario: Prompt forbids pseudo clicks
- **WHEN** the agent system prompt is built
- **THEN** it mentions `set_alarm` / `set_timer` and forbids writing raw `click <id>` / `Открыто:` as a substitute for tool calls

### Requirement: Human-Readable ui_action Results
Successful `ui_action` results recorded for the ReAct loop and chat fallbacks SHALL use short human language (e.g. «Нажал кнопку»), not `click <id>`.

#### Scenario: Click result is human
- **WHEN** `ui_action` click succeeds
- **THEN** the tool output string does not match `click <digits>`
