# Tasks — Telegram recipient verification

## 1. Contract

- [ ] 1.1 Capture the case where two chats match «Мама» or that name appears only in a bubble. Verify that Vox requests clarification without writing a draft or pressing Send.
- [ ] 1.2 Cover the case where a different chat becomes active after text entry but before Send. Verify that Vox aborts without sending or retrying there and reports the unverified result.

## 2. Implementation

- [ ] 2.1 Separate header and result-row evidence from transcript nodes.
- [ ] 2.2 Reacquire the window after navigation and polling, including recovery, and bind each click to the resolved chat.

## 3. Acceptance

- [ ] 3.1 Replay duplicate names, unique exact matches, app switches and stale click bounds with fake nodes, then verify on a test account.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
