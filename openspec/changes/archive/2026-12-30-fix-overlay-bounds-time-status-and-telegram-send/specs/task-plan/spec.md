## ADDED Requirements

### Requirement: Successful local time marks Plan COMPLETED
When a Plan task was created for a pure time/date instruction and the local time fast-path answers successfully (`error == null`, not stalled, not step-budget exhausted), the system SHALL mark that Plan task `COMPLETED` (visible under «Выполненные») and MUST NOT leave it `PAUSED` with reason `agent_error` / «Не удалось: agent_error».

#### Scenario: Time question lands in Выполненные
- **WHEN** the user asks «Скажи сколько сейчас времени» or «Какой сегодня день недели» and TTS speaks the correct local answer
- **THEN** Plan status for that task is `COMPLETED`, not `PAUSED`

#### Scenario: ActionMemory skips recipe but success=true
- **WHEN** the same successful time turn finishes with no UI automation steps
- **THEN** ActionMemory may skip recipe persistence (no UI steps) while recording turn success as true — not `success=false` from a false incomplete flag
