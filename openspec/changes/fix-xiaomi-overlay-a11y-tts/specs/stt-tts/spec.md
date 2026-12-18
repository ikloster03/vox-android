## MODIFIED Requirements

### Requirement: TTS Done Fallback Timeout
If TTS never fires `onDone`, the system SHALL use a deterministic text-length-based fallback timeout of at least 15 seconds (scaling with text length) capped by a high max bound, and SHALL NOT mark speak-done while `TextToSpeech.isSpeaking` is still true.

#### Scenario: Fallback scales then caps
- **WHEN** spoken text length grows
- **THEN** fallback timeout increases from a ≥15s floor until `TTS_DONE_FALLBACK_MAX_MS`

#### Scenario: Still speaking delays fallback
- **WHEN** the estimated timeout elapses but TTS is still speaking
- **THEN** the system waits until speaking ends (or the absolute max) before marking speak-done
