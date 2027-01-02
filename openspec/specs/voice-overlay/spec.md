# voice-overlay

## Purpose

Voice overlay session: Digital Assistant invocation, ReAct turn, TTS reply, and auto-STT continuation.

## Requirements

### Requirement: Overlay Session Lifecycle
The system SHALL present a TalkBack-safe overlay session when the Digital Assistant is invoked, and SHALL restart cleanly when a new invocation id arrives.

#### Scenario: New invocation restarts listening
- **WHEN** a new non-zero invocation id differs from the current session
- **THEN** the overlay resets to listening without leaving a stale busy/response state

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

### Requirement: Confirmation Voice Mode
When awaiting confirmation for a sensitive tool, the system SHALL speak a human-readable prompt and listen for confirm/deny phrases without claiming the action already succeeded.

#### Scenario: Pending confirmation prompt
- **WHEN** `send_telegram_message` (or another sensitive tool) needs confirmation
- **THEN** the overlay shows/speaks a confirmation summary without raw tool JSON or a fake «отправлено»

### Requirement: Microphone Stop On Overlay Close
When the overlay is hidden, destroyed, dismissed, or loses foreground while listening, the system SHALL immediately stop and release STT, cancel restart jobs, invalidate listen generation, abandon audio focus, and ignore late STT callbacks.

#### Scenario: Dismiss stops microphone immediately
- **WHEN** the user closes the overlay or the activity stops/destroys while STT is active
- **THEN** STT is stopped and destroyed, pending listen coroutines are cancelled, and late `onResults` are dropped without submitting to the agent

#### Scenario: Accepting a user phrase stops the mic
- **WHEN** a final recognized phrase is accepted and passed to the agent
- **THEN** STT stops immediately and does not keep listening during or after task execution

### Requirement: Voice Call Handoff Clears Overlay And Suppresses TTS
When the agent session receives a successful `call_contact` voice-call handoff, it SHALL mark the action run and Plan task `COMPLETED`, hide `ActionOverlay` immediately, dismiss `OverlayActivity` when the turn was started from the assistant overlay, stop any in-flight step TTS, and SHALL NOT play post-turn assistant TTS over the active phone call. The human-readable confirmation SHALL still be recorded in chat memory.

#### Scenario: Handoff completes and dismisses
- **WHEN** `call_contact` succeeds and the turn returns with a voice-call handoff flag
- **THEN** ActionOverlay is hidden, the Plan/ActionStep state is `COMPLETED`, OverlayActivity is finished, and no post-turn TTS utterance is started

#### Scenario: Chat memory still records the confirmation
- **WHEN** a successful call handoff finishes the turn
- **THEN** the assistant confirmation text (e.g. `Звоню: Жена (+7964…).`) is stored in `ChatMemoryStore` like a normal assistant reply

### Requirement: Explicit Overlay Dismiss Cleans Orphaned ActionOverlay
When the user explicitly dismisses `OverlayActivity` via «Закрыть», close control, or Back while an action may still be `RUNNING`, the session SHALL cancel the active agent job and clear/hide `ActionOverlay` so the blue highlight cannot remain orphaned. Mere `onStop` from backgrounding (e.g. dialer / `open_app`) SHALL NOT cancel the agent or tear down UI automation.

#### Scenario: Close button clears highlight
- **WHEN** the user taps «Закрыть» / X / Back on OverlayActivity during a RUNNING turn
- **THEN** the agent job is cancelled and ActionOverlay is hidden

#### Scenario: onStop does not cancel automation
- **WHEN** OverlayActivity receives `onStop` because another app (dialer, opened target) came to the foreground
- **THEN** the application-scoped ReAct job continues and ActionOverlay lifecycle follows the tracker (not an explicit session cancel)

### Requirement: Barge-In Stops TTS On Re-Invoke
When the Digital Assistant is re-invoked (`fromAssist=true` / new invocation id) or the user taps «Слушать снова», the system SHALL immediately stop TTS, cancel any pending TTS-done fallback / auto-listen job, and start exactly one fresh STT session after a short audio-path pause. Overlay `onStop` from `open_app` SHALL still leave TTS running.

#### Scenario: Long-press while speaking
- **WHEN** TTS is speaking and a new assist invocation arrives
- **THEN** `tts.stop()` runs before the remounted overlay starts listening, and the interrupted utterance does not trigger auto-listen

#### Scenario: Listen-again does not double-start STT
- **WHEN** the user taps «Слушать снова»
- **THEN** any in-flight listen coroutine is cancelled and only one `startListening` runs after the pause

### Requirement: Overlay Speaks Sanitized Assistant Text
Before TTS and before committing the overlay `responseText` for a finished agent turn, the session controller SHALL strip screen-failure dumps and other non-user technical context so the spoken utterance stays short and human.

#### Scenario: Tool error dump is not spoken
- **WHEN** the agent reply contains a `ScreenFailureContext` dump
- **THEN** `emitSpeak` / spoken text omits `Контекст экрана` / node lists while a brief human summary remains

### Requirement: Assistant presentation lifecycle

Vox SHALL keep rendering independent of ongoing execution and restrict listening to an active input or confirmation window.

#### Scenario: The screen reattaches during a pending confirmation
- **WHEN** the screen reattaches during a pending confirmation
- **THEN** the current prompt remains available without executing the tool or replaying an already consumed effect

#### Scenario: The user switches to text input or dismisses the overlay during speech
- **WHEN** the user switches to text input or dismisses the overlay during speech
- **THEN** the microphone closes and a late TTS callback cannot start listening again
