# Tasks: fix-stt-mic-lifecycle

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas for `voice-overlay` + `stt-tts`
- [x] `openspec validate --strict`

## 2. Policy + gate
- [x] `PostTtsAutoListenPolicy.shouldAutoListen` — только при `awaitingConfirmation`; иначе false
- [x] Pure `SttListenGate` (generation token) + unit tests
- [x] Update `PostTtsAutoListenPolicyTest` + Release E2E assertions

## 3. STT engine
- [x] `stopListening` / `destroy` / `hardReset` invalidate session generation + diagnostic logs
- [x] Drop late `onResults` / `onPartialResults` / `onEndOfSpeech` / `onError` when generation mismatch
- [x] Unit-testable gate coverage for drop-after-stop

## 4. Overlay + Chat + Voice session
- [x] Overlay: no post-task auto-listen; stop mic on submit / dismiss / dispose; gate callbacks
- [x] Confirmation: auto-listen only while awaiting confirmation
- [x] Chat: stop+release on pause/stop/dispose/send; ignore late results; mic only on explicit button
- [x] VoiceInteractionSession onHide/onDestroy: abandon focus + log stop

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
