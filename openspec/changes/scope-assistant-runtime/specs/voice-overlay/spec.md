# Spec Delta

## ADDED Requirements

### Requirement: Session-scoped assistant ownership

Vox SHALL isolate assistant sessions across service restarts and release session resources exactly once on final teardown.

#### Scenario: The service unbinds and immediately reconnects
- **WHEN** the service unbinds and immediately reconnects
- **THEN** a new session ignores old callbacks and no old overlay, host or microphone survives

#### Scenario: A host is recreated during an active run
- **WHEN** a host is recreated during an active run
- **THEN** the replacement observes one existing execution with no duplicated tool call or automatic listening
