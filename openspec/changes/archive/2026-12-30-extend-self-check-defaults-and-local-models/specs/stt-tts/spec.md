## ADDED Requirements

### Requirement: Self-Check local STT probe never holds the mic
A Self-Check local/offline STT readiness probe MUST NOT call `startListening` / keep a RecognitionService session open. File validation and engine init/destroy (or equivalent readiness) are allowed; audio focus and mic capture MUST be abandoned in `finally` if accidentally acquired.

#### Scenario: Probe without listening
- **WHEN** Self-Check validates a downloaded Whisper/GigaAM file (or attempts engine init)
- **THEN** no lasting STT listening session remains after the check completes
