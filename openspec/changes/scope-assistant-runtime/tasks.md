# Tasks — Session-scoped assistant ownership

## 1. Contract

- [ ] 1.1 Capture the case where the service unbinds and immediately reconnects. Verify that a new session ignores old callbacks and no old overlay, host or microphone survives.
- [ ] 1.2 Cover the case where a host is recreated during an active run. Verify that the replacement observes one existing execution with no duplicated tool call or automatic listening.

## 2. Implementation

- [ ] 2.1 Move runtime references into an injected owner with explicit attach, detach and close semantics.
- [ ] 2.2 Tag callbacks by session generation and release STT, TTS, overlay and service references on definitive shutdown.

## 3. Acceptance

- [ ] 3.1 Test idempotent close, process recreation and delayed STT and TTS callbacks with a fake owner and a TalkBack device run.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
