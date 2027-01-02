# Spec Delta

## ADDED Requirements

### Requirement: Assistant presentation lifecycle

Vox SHALL keep rendering independent of ongoing execution and restrict listening to an active input or confirmation window.

#### Scenario: The screen reattaches during a pending confirmation
- **WHEN** the screen reattaches during a pending confirmation
- **THEN** the current prompt remains available without executing the tool or replaying an already consumed effect

#### Scenario: The user switches to text input or dismisses the overlay during speech
- **WHEN** the user switches to text input or dismisses the overlay during speech
- **THEN** the microphone closes and a late TTS callback cannot start listening again
