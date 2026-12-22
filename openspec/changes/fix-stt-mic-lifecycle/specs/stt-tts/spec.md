## ADDED Requirements

### Requirement: STT Session Invalidation On Stop
The system SHALL invalidate the active STT session generation on `stopListening`, `hardReset`, and `destroy`, and SHALL drop any late `onResults` / `onPartialResults` / `onEndOfSpeech` / `onError` callbacks whose session token no longer matches. Dropped callbacks SHALL NOT be delivered to the caller and SHALL NOT trigger another `startListening`.

#### Scenario: Late result after stop is dropped
- **WHEN** STT was stopped or destroyed and a delayed `onResults` arrives for the previous session id
- **THEN** the engine logs a drop diagnostic and does not invoke `onFinalResult` on the previous listener

#### Scenario: Stop releases recognizer and focus
- **WHEN** `stopListening` or `destroy` is called
- **THEN** the recognizer is cancelled (and destroyed on `destroy`/`hardReset`), audio focus is abandoned, and diagnostics include `STT: stop reason=…` or `STT: destroy`

### Requirement: UI Listen Gate
Overlay and Chat UI layers SHALL keep a listen-generation token so that after stop/dismiss/submit, late STT callbacks are ignored and never submitted to the agent as a new or continued task.

#### Scenario: Chat mic off after send
- **WHEN** the user finishes a voice phrase in Chat and it is submitted
- **THEN** listening stops immediately and a late final result for that listen generation is ignored
