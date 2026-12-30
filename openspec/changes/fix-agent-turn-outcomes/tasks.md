# Tasks — Explicit turn outcomes

## 1. Contract

- [ ] 1.1 Capture the case where a confirmed tool returns an error or its goal cannot be verified. Verify that the run remains recoverable, no completion is announced and no successful recipe is saved.
- [ ] 1.2 Cover the case where the user rejects a pending action. Verify that the turn reports cancellation and neither executes the tool nor marks its Plan entry completed.

## 2. Implementation

- [ ] 2.1 Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary.
- [ ] 2.2 Feed the outcome through AgentSessionController and ActionTransparencyCoordinator after goal verification.

## 3. Acceptance

- [ ] 3.1 Cover confirmed success, rejection, follow-up, tool failure, exhausted budget and local answers in the session policy and release smoke suite.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
