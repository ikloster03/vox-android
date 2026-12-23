## ADDED Requirements

### Requirement: Tool calls from on-device models
`AgentOrchestrator` SHALL accept `ToolCall` objects produced by `OnDeviceToolCallParser` the same way as native OpenAI `tool_calls`, so on-device models can invoke safe and sensitive tools (`open_app`, `set_alarm`, system APIs, etc.) subject to existing confirmation rules.

#### Scenario: Local model requests open_app
- **WHEN** the active LLM is the on-device provider and the model emits a valid `<tool_call>` for `open_app`
- **THEN** the orchestrator executes `open_app` through the tool registry like a cloud tool call

#### Scenario: Sensitive tools still gated
- **WHEN** an on-device model emits a sensitive tool call
- **THEN** `ConfirmationGuard` still requires explicit confirmation before execution
