## ADDED Requirements

### Requirement: Skip Non-STT RecognitionServices
Automatic RecognitionService ranking SHALL exclude packages that are not general speech recognizers (for example Home Assistant Companion), so rotation after weak-match errors does not land on them.

#### Scenario: Home Assistant not auto-ranked
- **WHEN** candidates include `io.homeassistant.companion.android.minimal` alongside Google Speech Services
- **THEN** auto ranking omits the Home Assistant package

### Requirement: Rotate On Insufficient Permissions
`ERROR_INSUFFICIENT_PERMISSIONS` SHALL trigger service rotation when alternatives remain, and SHALL NOT consume the same-service recoverable retry budget.

#### Scenario: Permissions error rotates immediately
- **WHEN** STT returns `ERROR_INSUFFICIENT_PERMISSIONS` and other external services remain
- **THEN** `shouldRotateService` is true and `shouldRetry` is false
