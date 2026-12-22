# stt-tts

Speech recognition resilience and TTS completion policy.

## Requirements

### Requirement: RecognitionService Preference Order
In automatic mode the system SHALL prefer Google Speech Services over Google Search over AiAi (Android System Intelligence), and SHALL never bind to the host app's own RecognitionService stub for real STT.

#### Scenario: Google TTS ranks above AiAi
- **WHEN** both `com.google.android.tts` and `com.google.android.as` are installed
- **THEN** ranking selects Google Speech Services first

### Requirement: Rotate On Weak Match
The system SHALL rotate to the next ranked RecognitionService after `ERROR_NO_MATCH` (and related language/server weak-match errors) when alternatives remain.

#### Scenario: NO_MATCH with alternatives rotates
- **WHEN** STT returns `ERROR_NO_MATCH` and other external services remain
- **THEN** the engine rotates after the configured rotation delay policy

### Requirement: Hard Reset On Sticky Recognizer Errors
The system SHALL hard-reset (`cancel` + `destroy` + recreate) and retry on `ERROR_RECOGNIZER_BUSY` / `ERROR_SERVER_DISCONNECTED` / `ERROR_CLIENT` up to the configured retry budget.

#### Scenario: BUSY is recoverable
- **WHEN** startListening fails with `ERROR_RECOGNIZER_BUSY` and retries remain
- **THEN** `shouldRetry` is true and delay follows the retry policy

### Requirement: TTS Done Fallback Timeout
If TTS never fires `onDone`, the system SHALL use a deterministic text-length-based fallback timeout of at least 15 seconds (scaling with text length) capped by a high max bound, and SHALL NOT mark speak-done while `TextToSpeech.isSpeaking` is still true.

#### Scenario: Fallback scales then caps
- **WHEN** spoken text length grows
- **THEN** fallback timeout increases from a ≥15s floor until `TTS_DONE_FALLBACK_MAX_MS`

#### Scenario: Still speaking delays fallback
- **WHEN** the estimated timeout elapses but TTS is still speaking
- **THEN** the system waits until speaking ends (or the absolute max) before marking speak-done
