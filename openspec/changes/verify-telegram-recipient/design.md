# Design — Telegram recipient verification

## Context

TelegramChatContext can confuse a short message bubble with a title. A successful row click does not establish who owns the next composer. Can be reviewed independently.

## Goals / Non-Goals

- Goal — Require unique recipient evidence in the active Telegram window before entering text and before every send attempt.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Separate header and result-row evidence from transcript nodes. Reacquire the window after navigation and polling, including recovery, and bind each click to the resolved chat.

## Risks / Trade-offs

Some layouts hide identity. Stop with an accessible clarification when evidence is missing and preserve the existing no-blind-resend rule.

## Verification

Replay duplicate names, unique exact matches, app switches and stale click bounds with fake nodes, then verify on a test account. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
