# Tasks — Main-safe local storage

## 1. Contract

- [x] 1.1 Capture the case where note storage is delayed during typing. Verify that the editor remains responsive and the last accepted revision wins after writes settle.
- [x] 1.2 Cover the case where a Plan or task load fails at startup. Verify that the UI exposes retry and never commits an empty replacement over existing data.

## 2. Implementation

- [x] 2.1 Move SQLite and file work behind main-safe suspend APIs with an injected I/O dispatcher and serialize conflicting writes.
- [x] 2.2 Replace eager startup reads with explicit loading and enable debug StrictMode for disk access.

## 3. Acceptance

- [ ] 3.1 Exercise Notes, Tasks and Plan with slow and failing storage and inspect debug StrictMode during cold startup and editing.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
  - [x] 3.2a lintDebug / testDebugUnitTest / assembleDebug (PR #92 CI green on merge head)
  - [ ] 3.2b releaseE2eSmokeTest ×2 + device / StrictMode checks — owner/device

## 4. Review follow-up

- [x] 4.1 Exercise delayed first insert, rapid edits, editor changes and retry after a failed save.
- [x] 4.2 Cover partial SQLite reads and malformed files. Keep the last snapshot and block destructive replacement after a failed read.
- [x] 4.3 Cover deferred Plan startup and ordered persistence of UI callbacks.
- [ ] 4.4 Confirm StrictMode, TalkBack and Xiaomi device behavior on the updated revision. Record two release smoke passes for this revision.
