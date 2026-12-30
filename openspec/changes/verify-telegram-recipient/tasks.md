# Tasks — Telegram recipient verification

## 1. Contract

- [x] 1.1 Capture the case where two chats match «Мама» or that name appears only in a bubble. Verify that Vox requests clarification without writing a draft or pressing Send.
- [x] 1.2 Cover the case where a different chat becomes active after text entry but before Send. Verify that Vox aborts without sending or retrying there and reports the unverified result.

## 2. Implementation

- [x] 2.1 Separate header and result-row evidence from transcript nodes.
- [x] 2.2 Reacquire the window after navigation and polling, including recovery, and bind each click to the resolved chat.
- [x] 2.3 Reject missing intent across generic actions and replay, isolate turn state and recheck identity during polling.

## 3. Acceptance

- [x] 3.1a Replay duplicate names, unique exact matches, app switches and stale click bounds with fake nodes (`TelegramRecipientVerificationTest`).
- [x] 3.1c Add visible-header regressions for missing intent, alternate Send, delayed controls and replay.
- [ ] 3.1b Verify on a test account / device (Saved Messages or dedicated test chat on Xiaomi 17 / HyperOS / `org.telegram.messenger.web`) — cannot be done in this cloud agent.
- [x] 3.2a Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice.
- [ ] 3.2b Record device checks for affected surfaces (see PR Device Verification Checklist) — owner/device.
