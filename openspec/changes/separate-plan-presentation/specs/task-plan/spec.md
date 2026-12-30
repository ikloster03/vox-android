# Spec Delta

## ADDED Requirements

### Requirement: Plan presentation consistency

Vox SHALL render authoritative Plan transitions consistently across the list, editor and completed view without replaying commands.

#### Scenario: A voice command pauses an execution while its editor is visible
- **WHEN** a voice command pauses an execution while its editor is visible
- **THEN** the list and editor show the same paused ID and last step after navigation

#### Scenario: A user confirms deletion of an active run and returns to the list
- **WHEN** a user confirms deletion of an active run and returns to the list
- **THEN** execution stops once, the overlay disappears and the row no longer contributes to counts
