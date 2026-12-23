## 1. OpenSpec

- [x] 1.1 Scaffold `fix-call-contact-terminal-handoff` (proposal, tasks, delta specs)
- [x] 1.2 `openspec validate fix-call-contact-terminal-handoff --strict`

## 2. Terminal ReAct handoff

- [x] 2.1 Pure policy: successful `call_contact` Ok is terminal; Err is not
- [x] 2.2 `AgentOrchestrator`: after successful `call_contact`, finish turn with tool text — 0 further LLM calls; set handoff flags on `TurnResult`
- [x] 2.3 Failed `call_contact` continues ReAct / LLM recovery normally

## 3. Overlay / Plan / TTS lifecycle

- [x] 3.1 On voice-call handoff: mark tracker+Plan `COMPLETED`, hide `ActionOverlay`, suppress post-turn TTS, stop in-flight step TTS; still record assistant text in chat memory
- [x] 3.2 Signal `OverlayActivity` dismiss when handoff came from assist overlay
- [x] 3.3 Explicit «Закрыть» / Back: cancel active agent + clear orphaned `ActionOverlay`; do **not** cancel on mere `onStop`

## 4. Verification

- [x] 4.1 Unit tests: success terminates (0 extra LLM), COMPLETED / overlay / dismiss / skip TTS; failure is non-terminal
- [x] 4.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 4.3 `./gradlew releaseE2eSmokeTest` ×2
