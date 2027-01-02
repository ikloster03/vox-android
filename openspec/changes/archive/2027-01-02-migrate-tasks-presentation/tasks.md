# Tasks — Personal task presentation continuity

## 1. Contract

- [x] 1.1 Capture the case where the user submits quick add and rotates before the write finishes. Verify that one task appears in the intended project with the original due time.
- [x] 1.2 Cover the case where a filtered view resumes after a voice edit. Verify that the list reflects the latest stored state without replaying deletion or resetting the chosen filter.

## 2. Implementation

- [x] 2.1 Move personal task presentation into a feature route and TasksViewModel with immutable state and typed actions.
- [x] 2.2 Reuse VoxTasksStore and collect state with lifecycle awareness while keeping focus and keyboard control local.

## 3. Acceptance

- [ ] 3.1 Exercise duplicate submit, project deletion confirmation, RU/EN dates, keyboard overlap and accessible labels.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.

## Archive verification

All eight GitHub checks passed on the implementation PR. The integrated stage 6 tree matched main at 8e44cba. Both releaseE2eSmokeTest runs passed all 20 tests. Device checks remain open because no Android device was connected.
