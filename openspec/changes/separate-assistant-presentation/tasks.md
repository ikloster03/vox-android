# Tasks — Assistant presentation lifecycle

## 1. Contract

- [ ] 1.1 Capture the case where the screen reattaches during a pending confirmation. Verify that the current prompt remains available without executing the tool or replaying an already consumed effect.
- [ ] 1.2 Cover the case where the user switches to text input or dismisses the overlay during speech. Verify that the microphone closes and a late TTS callback cannot start listening again.

## 2. Implementation

- [ ] 2.1 Expose immutable presentation state and typed events through a lifecycle-aware host adapter and screen ViewModel.
- [ ] 2.2 Keep the service-owned execution, speech resources and cancellation authority outside the view and identify consumable effects by session.

## 3. Acceptance

- [ ] 3.1 Verify rotation, text mode, hide, dialer handoff, confirmation and TalkBack focus with fake speech callbacks and on device.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
