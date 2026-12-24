## ADDED Requirements

### Requirement: Successful local time fast-path is a clean turn
A pure time/date question answered via the local `get_current_time` / clock fast-path with a non-empty natural-language answer and `error == null` SHALL be treated as a successful agent turn. The turn MUST NOT be classified as incomplete solely because ActionMemory recipe persistence is skipped (no UI steps).

#### Scenario: Time answer is not agent_error
- **WHEN** the user asks «Скажи сколько сейчас времени» (or an equivalent pure time/date question) and the fast-path returns a local answer
- **THEN** session completion policy marks the turn successful (no `ActionStep` `FAILED` / `agent_error` solely from that path)
