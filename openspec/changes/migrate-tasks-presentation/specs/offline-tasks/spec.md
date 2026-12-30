# Spec Delta

## Purpose

Personal tasks have projects, due dates and quick entry that must remain distinct from Plan automation. Recomposition can repeat effects if edits lack a single owner. This capability defines the contract for personal task presentation continuity.

## ADDED Requirements

### Requirement: Personal task presentation continuity

Vox SHALL preserve task filters, draft state and single execution of user actions across lifecycle changes.

#### Scenario: The user submits quick add and rotates before the write finishes
- **WHEN** the user submits quick add and rotates before the write finishes
- **THEN** one task appears in the intended project with the original due time

#### Scenario: A filtered view resumes after a voice edit
- **WHEN** a filtered view resumes after a voice edit
- **THEN** the list reflects the latest stored state without replaying deletion or resetting the chosen filter
