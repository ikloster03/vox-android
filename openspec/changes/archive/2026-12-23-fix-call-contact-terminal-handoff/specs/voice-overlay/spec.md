## ADDED Requirements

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
