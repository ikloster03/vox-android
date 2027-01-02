# Tasks — Plan presentation consistency

## 1. Contract

- [x] 1.1 Capture the case where a voice command pauses an execution while its editor is visible. Verify that the list and editor show the same paused ID and last step after navigation.
- [x] 1.2 Cover the case where a user confirms deletion of an active run and returns to the list. Verify that execution stops once, the overlay disappears and the row no longer contributes to counts.

## 2. Implementation

- [x] 2.1 Introduce PlanViewModel and lifecycle-aware routes consuming the execution and repository contracts.
- [x] 2.2 Send resume, pause and confirmed deletion through ID-based use cases and derive counts from the same state.

## 3. Acceptance

- [x] 3.1 Verify list filtering, completed count, stale dialog rejection, recreation and repeated resume using a fake execution owner.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.

[CI run 53278146000](https://github.com/ikloster03/vox-android/actions/runs/53278146000) passed unit tests, Android lint and the debug build. Dedicated smoke repeats and device checks remain pending.

## Archive verification

All eight GitHub checks passed on the implementation PR. The integrated stage 6 tree matched main at 8e44cba. Both releaseE2eSmokeTest runs passed all 20 tests. Device checks remain open because no Android device was connected.
