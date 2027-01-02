# Tasks — Assistant presentation lifecycle

## 1. Contract

- [x] 1.1 Capture the case where the screen reattaches during a pending confirmation. Verify that the current prompt remains available without executing the tool or replaying an already consumed effect.
- [x] 1.2 Cover the case where the user switches to text input or dismisses the overlay during speech. Verify that the microphone closes and a late TTS callback cannot start listening again.

## 2. Implementation

- [x] 2.1 Expose immutable presentation state and typed events through a lifecycle-aware host adapter and screen ViewModel.
- [x] 2.2 Keep the service-owned execution, speech resources and cancellation authority outside the view and identify consumable effects by session.

## 3. Acceptance

- [ ] 3.1 Verify rotation, text mode, hide, dialer handoff, confirmation and TalkBack focus with fake speech callbacks and on device.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.

## Archive verification

All eight GitHub checks passed on the implementation PR. The integrated stage 6 tree matched main at 8e44cba. Both releaseE2eSmokeTest runs passed all 20 tests. Device checks remain open because no Android device was connected.
