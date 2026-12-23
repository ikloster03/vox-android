## MODIFIED Requirements

### Requirement: Post-TTS Auto Listen
After a confirmation prompt finishes speaking, the system SHALL auto-start STT once (TTS done or fallback), with a short pause to avoid echo. After a final task reply the system SHALL NOT auto-start STT.

#### Scenario: Auto-listen after matching speakDone
- **WHEN** voice mode is on, the agent is idle, `awaitingConfirmation` is true, and `speakDoneSeq` equals the spoken utterance seq
- **THEN** STT auto-starts after `POST_TTS_PAUSE_MS`

#### Scenario: Quiet NO_MATCH does not error-loop
- **WHEN** confirmation auto-listen STT returns a benign no-speech error (`ERROR_NO_MATCH` / speech timeout)
- **THEN** the UI returns to a ready/done or confirmation state without showing an error body or restarting an infinite listen loop

#### Scenario: No auto-listen after final reply
- **WHEN** voice mode is on, the agent is idle, `awaitingConfirmation` is false, and `speakDoneSeq` equals the final-reply seq
- **THEN** STT does not auto-start; ambient speech is not submitted unless the user taps «Слушать снова», re-invokes the assistant, or presses Chat mic

## ADDED Requirements

### Requirement: Microphone Stop On Overlay Close
When the overlay is hidden, destroyed, dismissed, or loses foreground while listening, the system SHALL immediately stop and release STT, cancel restart jobs, invalidate listen generation, abandon audio focus, and ignore late STT callbacks.

#### Scenario: Dismiss stops microphone immediately
- **WHEN** the user closes the overlay or the activity stops/destroys while STT is active
- **THEN** STT is stopped and destroyed, pending listen coroutines are cancelled, and late `onResults` are dropped without submitting to the agent

#### Scenario: Accepting a user phrase stops the mic
- **WHEN** a final recognized phrase is accepted and passed to the agent
- **THEN** STT stops immediately and does not keep listening during or after task execution
