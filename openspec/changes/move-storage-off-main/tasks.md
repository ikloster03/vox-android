# Tasks — Main-safe local storage

## 1. Contract

- [ ] 1.1 Capture the case where note storage is delayed during typing. Verify that the editor remains responsive and the last accepted revision wins after writes settle.
- [ ] 1.2 Cover the case where a Plan or task load fails at startup. Verify that the UI exposes retry and never commits an empty replacement over existing data.

## 2. Implementation

- [ ] 2.1 Move SQLite and file work behind main-safe suspend APIs with an injected I/O dispatcher and serialize conflicting writes.
- [ ] 2.2 Replace eager startup reads with explicit loading and enable debug StrictMode for disk access.

## 3. Acceptance

- [ ] 3.1 Exercise Notes, Tasks and Plan with slow and failing storage and inspect debug StrictMode during cold startup and editing.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
