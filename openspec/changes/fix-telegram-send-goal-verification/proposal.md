# Proposal: fix-telegram-send-goal-verification

## Why

Live diagnostics from **Vox 0.23.0 (2300)** on Xiaomi 17 / Android 16 (HyperOS, Telegram Web) show a **triple-send** of the same message («Я тебя люблю»):

1. First Send click (`ACTION_CLICK ok` on «Отправить») **succeeds** — composer clears (`composerStuck=false`).
2. Post-send empty composer restores the normal paperclip («Прикрепить медиа»). `looksLikeAttachSheetOpen` treats any label containing `прикреп` as an open sheet → **false `attachOpen=true`**.
3. Adapter presses **Back** («dismiss via Back»), which leaves the chat for the Telegram **chat list** (`Поиск`, `Новое сообщение`, …).
4. `findSendButton` fails; retry falls back to **stale** Send bounds `id=23` and taps the chat-list bottom area (Profile tab).
5. Tool returns «не удалось отправить» → recovery / LLM calls `send_telegram_message` again → **duplicate sends**.

Root cause class: verify goal state by negative heuristics (attach icon) instead of positive chat transcript evidence; blind stale-bounds retry after leaving the chat.

Follow-up: occurrence count alone can false-confirm when an **older** identical message is still on screen (or a virtualized list keeps `afterCount == beforeCount`). Goal verification for messengers, email, tasks, and notes must also correlate the latest matching item's **date/time** with `taskStartedAt` / `sendStartedAt`.

## What Changes

1. **Positive goal-state verification first** — after Send settle, confirm the outgoing text appears in the chat transcript (`afterCount > beforeCount`, or visible bubble + empty composer). On confirm: **SUCCESS immediately** — no Back, no retry.
2. **Strict attach-sheet detection** — a lone composer paperclip («Прикрепить» / «Прикрепить медиа» / «Attach») is **not** an open sheet. Require ≥2 distinct sheet-only items (Галерея/Файл/Геопозиция/…); never `attachOpen=true` when the empty composer is visible without those items.
3. **No stale Send retries** — never click distilled Send bounds when `findSendButton` is null or the screen is the chat list. Only Back-dismiss a **real** attach sheet when the message is not already confirmed sent. If Send clicked, composer empty, and failure is unproven: do **not** instruct a blind resend.
4. **Shared `GoalTimestampVerifier`** — correlate UI time/date cues or structured `createdAtMs`/`updatedAtMs` with the task window (`±60s`, minute-display slack). Telegram send combines count **and** timestamp; stale yesterday / earlier-hour matches do not confirm.

## Capabilities

- `telegram-automation` (MODIFIED) — post-send goal verification, attach-sheet heuristic, retry guards, timestamp correlation
- `agent-tools` (ADDED) — shared timestamp-aware goal verification for messengers / email / tasks / notes

## Impact

`:core-data` (`GoalTimestampVerifier`), `:feature-a11y` (`TelegramSendClickPolicy`, `TelegramAdapter`, unit tests), `AGENTS.md`. Honesty invariant unchanged: never fake «Сообщение отправлено». Do not merge without green `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, and `releaseE2eSmokeTest` ×2.
