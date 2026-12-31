## ADDED Requirements

### Requirement: Catch Zero-Tool Completion Claims On Device Actions
When the user request is a device-action intent and the model returns `tools=[]` with zero executed tools, the orchestrator SHALL treat assistant text that claims a completed or verified device state as a hallucination (status/completion phrases), not only raw pseudo-tool narration.

#### Scenario: Cancel alarm copied from chat history
- **WHEN** the user says «Отмени будильник на 17:30» and the model replies «Будильник на 17:30 отключён — в списке он теперь «Отключено».» with `tools=[]`
- **THEN** the orchestrator does not accept the turn as success and issues a corrective reminder that no tool ran and nothing happened on the device

#### Scenario: Legitimate Q&A is not blocked
- **WHEN** the user asks «Сколько будет 2+2?» and the model answers without tools
- **THEN** the orchestrator accepts the answer (no device-action guard)

#### Scenario: Clarifying question is not blocked
- **WHEN** the user says «Поставь будильник» and the model asks «Какое время будильника поставить?» with `tools=[]` and no completion claim
- **THEN** the clarifying question is returned to the user without a forced tool retry

### Requirement: Retry With Required Tool Choice Then Fail Closed
On a detected zero-tool device-action hallucination the orchestrator SHALL retry once with a strict reminder and OpenAI-compatible `tool_choice="required"` when supported (HTTP 400 falls back to `"auto"`). Persistent empty tools with another completion/pseudo claim MUST fail closed with a localized error and MUST NOT persist the fabricated claim into chat history.

#### Scenario: Fail closed without poisoning memory
- **WHEN** both the first and second replies claim «будильник отключён» with `tools=[]`
- **THEN** the user sees a localized «модель не вызвала инструменты» error, ReAct history does not keep the fabricated assistant texts, and no successful completion is recorded for the turn
