## ADDED Requirements

### Requirement: Barge-In Stops TTS On Re-Invoke
When the Digital Assistant is re-invoked (`fromAssist=true` / new invocation id) or the user taps «Слушать снова», the system SHALL immediately stop TTS, cancel any pending TTS-done fallback / auto-listen job, and start exactly one fresh STT session after a short audio-path pause. Overlay `onStop` from `open_app` SHALL still leave TTS running.

#### Scenario: Long-press while speaking
- **WHEN** TTS is speaking and a new assist invocation arrives
- **THEN** `tts.stop()` runs before the remounted overlay starts listening, and the interrupted utterance does not trigger auto-listen

#### Scenario: Listen-again does not double-start STT
- **WHEN** the user taps «Слушать снова»
- **THEN** any in-flight listen coroutine is cancelled and only one `startListening` runs after the pause
