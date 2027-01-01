# Tasks — Stable tool dispatch contracts

## 1. Contract

- [x] 1.1 Capture the case where the same mocked provider requests a sensitive tool before and after extraction. Verify that both paths expose the same arguments, prompt once and produce identical verified outcomes.
- [x] 1.2 Cover the case where two groups register the same tool name. Verify that assembly fails with the duplicate name before either handler runs.

## 2. Implementation

- [x] 2.1 Extract messaging, navigation, accessibility and Plan registrations behind a registry that rejects duplicate names.
- [x] 2.2 Separate turn planning, guarded invocation and outcome mapping while keeping the existing orchestrator facade.

## 3. Acceptance

- [x] 3.1 Replay success, corrective retry, provider fallback, step exhaustion and cancellation with deterministic mocks.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
