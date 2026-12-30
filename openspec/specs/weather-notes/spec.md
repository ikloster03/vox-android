# weather-notes

## Purpose

Safe tools for weather (`get_weather`) and notes (`create_note`).

## Requirements

### Requirement: Native Weather Tool
For weather questions the agent SHALL call `get_weather` (SAFE, no confirmation) instead of opening a weather app and scraping the screen, and SHALL NOT claim the weather tool is unavailable when it is registered.

#### Scenario: Weather tool returns summary without confirmation
- **WHEN** the LLM calls `get_weather` with an optional city
- **THEN** the tool executes immediately and returns a human-readable summary (or a clear error), with `awaitingConfirmation` false

#### Scenario: Offline / mocked path stays deterministic
- **WHEN** tests inject a fake weather callback (no real network)
- **THEN** the ReAct turn completes with the mocked summary and does not require network I/O

#### Scenario: Hallucinated missing weather tool is corrected
- **WHEN** the model says the weather tool is missing with `tools=[]`
- **THEN** a corrective retry forces a real `get_weather` call

### Requirement: Create Note Is Safe And Real
`create_note` SHALL run without confirmation and SHALL not treat hallucinated «Заметки открыты» / `[tools_used: …]` text as success.

#### Scenario: create_note executes on tool call
- **WHEN** the LLM calls `create_note` with title/body
- **THEN** the note bridge is invoked and the assistant reply reflects the real tool result
