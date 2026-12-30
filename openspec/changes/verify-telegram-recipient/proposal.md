# Proposal — Telegram recipient verification

## Why

TelegramChatContext can confuse a short message bubble with a title. A successful row click does not establish who owns the next composer.

## What Changes

- Require unique recipient evidence in the active Telegram window before entering text and before every send attempt.
- Replay duplicate names, unique exact matches, app switches and stale click bounds with fake nodes, then verify on a test account.

## Capabilities

### New Capabilities



### Modified Capabilities

- `telegram-automation` — Require unique recipient evidence in the active Telegram window before entering text and before every send attempt.

## Impact

Roadmap 02/24. Can be reviewed independently. Separate header and result-row evidence from transcript nodes. Reacquire the window after navigation and polling, including recovery, and bind each click to the resolved chat.
