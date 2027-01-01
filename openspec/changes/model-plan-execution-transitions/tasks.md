# Tasks — Legal Plan execution transitions

## 1. Contract

- [x] 1.1 Capture the case where a prior run reports success after cancellation or a newer resume. Verify that the stale event cannot complete the current task or resurrect the cancelled run.
- [x] 1.2 Cover the case where the process restarts during execution and the user resumes. Verify that the same task is paused then resumed with its original instruction and one copy of step context.

## 2. Implementation

- [x] 2.1 Model a pure transition table over existing persisted statuses plus transient confirmation state and run identity.
- [x] 2.2 Apply verified outcomes atomically and map interrupted or recoverable failures to PAUSED with the last completed step.

## 3. Acceptance

- [x] 3.1 Enumerate legal and forbidden transitions, competing terminal events, old JSON and repeated restart fixtures.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
