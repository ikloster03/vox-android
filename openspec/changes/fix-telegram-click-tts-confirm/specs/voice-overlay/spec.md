## ADDED Requirements

### Requirement: Overlay Speaks Sanitized Assistant Text
Before TTS and before committing the overlay `responseText` for a finished agent turn, the session controller SHALL strip screen-failure dumps and other non-user technical context so the spoken utterance stays short and human.

#### Scenario: Tool error dump is not spoken
- **WHEN** the agent reply contains a `ScreenFailureContext` dump
- **THEN** `emitSpeak` / spoken text omits `Контекст экрана` / node lists while a brief human summary remains
