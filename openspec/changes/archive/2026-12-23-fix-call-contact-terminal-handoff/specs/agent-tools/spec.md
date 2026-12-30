## ADDED Requirements

### Requirement: Successful call_contact Terminates ReAct
A successful `call_contact` (`ToolResult.Ok` after `ACTION_CALL` / `ACTION_DIAL`) SHALL end the ReAct turn immediately with the tool confirmation text and SHALL NOT start another LLM completion. `ToolResult.Err` SHALL NOT be terminal.

#### Scenario: Successful call ends the loop
- **WHEN** the LLM calls `call_contact` and the tool returns Ok (e.g. `Звоню: Жена (+7964…).`)
- **THEN** the turn's `assistantText` is that confirmation, `toolsUsed` contains `call_contact`, and no further LLM request is made in the same turn

#### Scenario: Failed call is not terminal
- **WHEN** `call_contact` returns Err (permission missing, contact not found, dial failed)
- **THEN** the orchestrator feeds the tool error back into history and continues the ReAct loop so the LLM can answer the user

#### Scenario: Handoff flags for the voice session
- **WHEN** a successful `call_contact` terminates the turn
- **THEN** `TurnResult` signals a voice-call handoff so the session can skip post-turn TTS, complete the action plan, hide the action overlay, and dismiss the assistant overlay
