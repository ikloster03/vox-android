# Tasks — Notes editor continuity

## 1. Contract

- [x] 1.1 Capture the case where the user types in note A then selects B before debounce expires. Verify that only A receives the pending text and B retains its own body.
- [x] 1.2 Cover the case where the screen rotates during a failed save. Verify that the draft stays editable, a retry is offered and no duplicate note appears.

## 2. Implementation

- [x] 2.1 Extract :feature-notes with a route, NotesViewModel, immutable UiState, actions and lifecycle-aware collection.
- [x] 2.2 Serialize per-note revisions in the owner and retain compact selection state while keeping durable text in storage.

## 3. Acceptance

- [ ] 3.1 Test virtual-time debounce, switching, retry, notebook filters, confirmed deletion and TalkBack focus in the writer UI.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.

## Archive verification

All eight GitHub checks passed on the implementation PR. The integrated stage 6 tree matched main at 8e44cba. Both releaseE2eSmokeTest runs passed all 20 tests. Device checks remain open because no Android device was connected.
