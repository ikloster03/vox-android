# Tasks — Unambiguous voice consent

## 1. Contract

- [x] 1.1 Capture the case where deletion is pending and the user says «нет, не делай», «не подтверждаю» or “do not confirm”. Verify that no tool runs and a clear refusal drops the pending request.
- [x] 1.2 Cover the case where the user says «да, конечно» twice for one pending deletion. Verify that only the first reply authorizes that deletion and a later reply cannot repeat it.

## 2. Implementation

- [x] 2.1 Route overlay and typed replies through one matcher.
- [x] 2.2 Handle vetoes before whole-phrase RU/EN assent and remove the permissive prefix fallback in ConfirmationGuard.
- [x] 2.3 Atomically claim the exact pending action and reject cleared or replaced requests.
- [x] 2.4 Drop pending consent on explicit dismissal and Stop. Keep ordinary commands on the normal task path.

## 3. Acceptance

- [x] 3.1 Exercise ambiguous replies, punctuation, late STT callbacks and ordinary commands containing «да» through both input paths.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
