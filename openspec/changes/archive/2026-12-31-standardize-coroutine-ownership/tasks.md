# Tasks — Owned asynchronous work

## 1. Contract

- [x] 1.1 Capture the case where a screen rotates during an active automation. Verify that the session continues once and the old collector stops updating UI.
- [x] 1.2 Cover the case where a session closes before an STT result arrives. Verify that its jobs and audio resources are released and the result cannot affect the next session.

## 2. Implementation

- [x] 2.1 Inject dispatcher providers and assign screen, service, session and application jobs to explicit owners.
- [x] 2.2 Propagate CancellationException and isolate durable commits from short-lived collectors.

## 3. Acceptance

- [x] 3.1 Advance virtual time through cancellation, rotation and concurrent close events and assert no orphan child jobs.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
  - [x] 3.2a lintDebug / testDebugUnitTest / assembleDebug (PR #93 CI green on merge head)
  - [ ] 3.2b releaseE2eSmokeTest ×2 + device checks for STT/overlay surfaces — owner/device

## 4. Integration with storage changes

- [x] 4.1 Serialize deferred Plan transitions with later suspend mutations. Retain the delayed startup and damaged-file regression tests.
- [x] 4.2 Cover collector cancellation during post-TTS delay. Cancel retry timers with their recognizer session.
