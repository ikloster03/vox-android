# voice-overlay

Voice overlay session: Digital Assistant invocation, ReAct turn, TTS reply, and auto-STT continuation.

## Requirements

### Requirement: Overlay Session Lifecycle
The system SHALL present a TalkBack-safe overlay session when the Digital Assistant is invoked, and SHALL restart cleanly when a new invocation id arrives.

#### Scenario: New invocation restarts listening
- **WHEN** a new non-zero invocation id differs from the current session
- **THEN** the overlay resets to listening without leaving a stale busy/response state

### Requirement: Post-TTS Auto Listen
After the assistant finishes speaking, the system SHALL auto-start STT only once TTS completion is observed (or a deterministic fallback timeout), with a short pause to avoid capturing TTS echo.

#### Scenario: Auto-listen after matching speakDone
- **WHEN** voice mode is on, the agent is idle, and `speakDoneSeq` equals the spoken utterance seq
- **THEN** STT auto-starts after `POST_TTS_PAUSE_MS`

#### Scenario: Quiet NO_MATCH does not error-loop
- **WHEN** auto-listen STT returns a benign no-speech error (`ERROR_NO_MATCH` / speech timeout)
- **THEN** the UI returns to a ready/done state without showing an error body or restarting an infinite listen loop

### Requirement: Confirmation Voice Mode
When awaiting confirmation for a sensitive tool, the system SHALL speak a human-readable prompt and listen for confirm/deny phrases without claiming the action already succeeded.

#### Scenario: Pending confirmation prompt
- **WHEN** `send_telegram_message` (or another sensitive tool) needs confirmation
- **THEN** the overlay shows/speaks a confirmation summary without raw tool JSON or a fake «отправлено»
