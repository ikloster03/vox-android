# Spec Delta

## Purpose

NotesScreen owns debounce, persistence and selection in Compose state. Disposing the editor can interrupt a pending save. This capability defines the contract for notes editor continuity.

## ADDED Requirements

### Requirement: Notes editor continuity

Vox SHALL keep the selected note and latest draft consistent through screen recreation, rapid switching and save failure.

#### Scenario: The user types in note A then selects B before debounce expires
- **WHEN** the user types in note A then selects B before debounce expires
- **THEN** only A receives the pending text and B retains its own body

#### Scenario: The screen rotates during a failed save
- **WHEN** the screen rotates during a failed save
- **THEN** the draft stays editable, a retry is offered and no duplicate note appears
