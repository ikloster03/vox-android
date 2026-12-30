## ADDED Requirements

### Requirement: Fresh Time And Weather Tool Calls
For time questions the agent SHALL call `get_current_time` (not reuse times from chat history). For weather questions the agent SHALL call `get_weather`. If the model claims those tools are missing or answers from stale history with `tools=[]`, the orchestrator SHALL corrective-retry with a tool reminder.

#### Scenario: Time question ignores history clock
- **WHEN** the user asks «который час» and history contains an older «Сейчас 11:38»
- **THEN** the turn refreshes prompt time and obtains a real `get_current_time` tool call (via model or corrective retry)

#### Scenario: Weather missing-tool claim retries
- **WHEN** the model replies that it has no weather tool with `tools=[]` on a weather question
- **THEN** the orchestrator issues a `get_weather` reminder and retries
