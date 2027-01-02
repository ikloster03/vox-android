# Tasks: fix-telegram-send-goal-verification

## 1. OpenSpec
- [x] 1.1 Draft proposal + delta `telegram-automation` spec
- [x] 1.2 `openspec validate --strict` for this change id
- [x] 1.3 Extend deltas for timestamp-aware goal verification (`agent-tools` + telegram scenarios)

## 2. Attach-sheet heuristic (false positive)
- [x] 2.1 Composer paperclip («Прикрепить» / «Прикрепить медиа» / «Attach») alone MUST NOT set `attachOpen`
- [x] 2.2 Real sheet requires ≥2 distinct sheet-only items (Галерея, Файл, Геопозиция, …)
- [x] 2.3 Unit tests: post-send empty chat screen → `attachOpen=false`; genuine multi-item sheet → `true`

## 3. Positive goal-state verification
- [x] 3.1 Count message occurrences in chat before Send; after settle require `afterCount > beforeCount` (+ empty composer) or visible bubble + empty composer
- [x] 3.2 On confirmed send: return success immediately — zero Back, zero retries
- [x] 3.3 Unit tests: before/after count when the same text already existed in chat; post-send success path

## 4. Stale-bounds / chat-list retry guards
- [x] 4.1 Never click stale Send match when `findSendButton` is null or screen looks like chat list
- [x] 4.2 Back only for a genuine attach sheet when send is not already confirmed
- [x] 4.3 Uncertain post-click empty-composer state MUST NOT push a blind `send_telegram_message` resend
- [x] 4.4 Unit tests: chat-list screen detection; no stale retry decision; honest non-resend status

## 5. Timestamp-aware goal verification
- [x] 5.1 Shared `GoalTimestampVerifier` (UI cues + structured `createdAtMs`/`updatedAtMs`)
- [x] 5.2 Telegram send: combine count with `sendStartedAt` correlation; log breakdown
- [x] 5.3 Unit tests: virtualized fresh HH:mm, stale yesterday/earlier hour, minute boundary, structured store
- [x] 5.4 Document in `AGENTS.md` + OpenSpec

## 6. Verification
- [x] 6.1 `openspec validate --strict`
- [x] 6.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 6.3 `./gradlew releaseE2eSmokeTest` twice (both green)
- [x] 6.4 Push to PR #67 against `main` (do not merge); Device Verification Checklist in PR body
