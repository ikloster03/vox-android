# Tasks — Explicit turn outcomes

## 1. Contract

- [x] 1.1 Capture the case where a confirmed tool returns an error or its goal cannot be verified. Verify that the run remains recoverable, no completion is announced and no successful recipe is saved.
- [x] 1.2 Cover the case where the user rejects a pending action. Verify that the turn reports cancellation and neither executes the tool nor marks its Plan entry completed.

## 2. Implementation

- [x] 2.1 Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary.
- [x] 2.2 Feed the outcome through AgentSessionController and ActionTransparencyCoordinator after goal verification.
- [x] 2.3 Keep unresolved tool failures across the whole turn and step-budget continuation; passive or unrelated later tools must not clear them.
- [x] 2.4 Re-arm the same Plan entry on continuation / confirmation / clarification resume so a later Completed can finish the original task.
- [x] 2.5 Treat clarifying questions and ambiguous Telegram recipients as NeedsInput without the yes/no confirmation prompt.
- [x] 2.6 Key failures by action identity (tool + normalized target); a success for another target must not clear them.
- [x] 2.7 Passive tools clear their own later success; soft observations may clear when a primary goal is verified; weather without success stays Failed.
- [x] 2.8 Screen handoffs clear only on verified goal evidence; resume after unconfirmed send must not blind-resend; alarm gate must not fail a confirmed deletion.

## 3. Acceptance

- [x] 3.1 Cover confirmed success, rejection, follow-up, tool failure, exhausted budget and local answers in the session policy and release smoke suite.
- [x] 3.2a Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice.
- [ ] 3.2b Record device checks for affected surfaces (Xiaomi 17 / HyperOS / TalkBack) — cannot be done in this cloud environment.
