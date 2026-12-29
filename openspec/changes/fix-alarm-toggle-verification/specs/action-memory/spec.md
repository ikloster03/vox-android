## ADDED Requirements

### Requirement: Idempotent Toggle Replay
ActionMemory SHALL record `set_toggle` steps with their desired state and row
context, and replay SHALL skip the click when the switch already has that state.
Legacy alarm toggle clicks SHALL honor the goal parsed from the current request.

#### Scenario: Replayed toggle already in desired state
- **WHEN** a recipe step disables the `16:30` alarm and that switch is already off
- **THEN** replay performs no click and the step succeeds
