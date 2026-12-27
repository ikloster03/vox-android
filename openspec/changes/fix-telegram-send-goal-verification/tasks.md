# Tasks: fix-telegram-send-goal-verification

## 1. OpenSpec
- [x] 1.1 Draft proposal + delta `telegram-automation` spec
- [x] 1.2 `openspec validate --strict` for this change id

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

## 5. Verification
- [x] 5.1 `openspec validate --strict`
- [x] 5.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.3 `./gradlew releaseE2eSmokeTest` twice (both green)
- [x] 5.4 Conventional Commit + PR against `main` (do not merge); Device Verification Checklist in PR body
