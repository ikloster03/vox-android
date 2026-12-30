# Spec Delta

## ADDED Requirements

### Requirement: Explicit turn outcomes

Vox SHALL use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.

#### Scenario: A confirmed tool returns an error or its goal cannot be verified
- **WHEN** a confirmed tool returns an error or its goal cannot be verified
- **THEN** the run remains recoverable, no completion is announced and no successful recipe is saved

#### Scenario: The user rejects a pending action
- **WHEN** the user rejects a pending action
- **THEN** the turn reports cancellation and neither executes the tool nor marks its Plan entry completed
