# Proposal: fix-overlay-bounds-time-status-and-telegram-send

## Why

Live diagnostics from Vox 0.22.1 on Xiaomi 17 / Android 16 (API 36, HyperOS) show three remaining user-facing failures after the 0.22.0→0.22.1 crash wrap:

1. **Action overlay never appears** — `HighlightView` construction throws  
   `IllegalArgumentException: Cannot coerce value to an empty range: maximum -155.0 is less than minimum 26.0`  
   (from `layoutPill` `coerceIn` when `screenW` is still ~1px / pre-layout). `runCatching` swallows it → `show skipped — view not attached`. No emerald perimeter / status pill.
2. **Time/date fast-path answers correctly but Plan stays PAUSED** — «Скажи сколько сейчас времени» / weekday speak the right local answer, yet `ActionStep` → `FAILED (agent_error)` and Plan → `PAUSED` because `recordActionMemory=false` on the local time path is treated as an incomplete / failed turn.
3. **`send_telegram_message` clicks Attach instead of Send and claims success** — text is typed into Telegram Web (`org.telegram.messenger.web`), then the Attach / media control is activated (composer text remains, Send paper-plane unused). Attach sheet can hide the composer from the a11y tree so post-click “composer cleared?” falsely passes; the assistant narrates «Отправил…».

## What Changes

1. **Safe overlay geometry** — every `coerceIn` / pill / corner path in `ActionOverlayGeometry` (+ call sites) MUST tolerate `width/height ≤ 0` and `max < min` (use `safeMax = maxOf(min, max)` / early defaults). `HighlightView` MUST construct and attach without throwing; perimeter + bottom pill render once sized.
2. **Successful local time completes Plan** — a clean time/date fast-path (`error == null`, not stalled / not budget-exhausted) MUST mark `ActionStep` COMPLETED, Plan `COMPLETED` («Выполненные»), and ActionMemory `success=true` while still skipping recipe persistence when there are no UI steps. Never `PAUSED` / `agent_error` for a spoken correct local answer.
3. **Honest Telegram Send** — after SET_TEXT, poll longer (~1.5–2s) for the real Send control; match only «Отправить» / «Send» (exclude Attach / media / mic / voice / emoji); geometric fallback only to the rightmost eligible composer-row control after exclusions; verify composer cleared **and** attach sheet not open; one retry after dismissing accidental attach; otherwise honest partial error (never fake «Отправил»).

## Capabilities

- `action-transparency` (MODIFIED) — overlay geometry must not throw; chrome must attach
- `agent-tools` / `task-plan` (MODIFIED) — successful local time → COMPLETED
- `telegram-automation` (MODIFIED) — Send matching, exclusions, post-send honesty

## Impact

`:feature-a11y`, `:core-agent`, `:app` (+ unit / Release E2E). Do not merge without green `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, and `releaseE2eSmokeTest` ×2.
