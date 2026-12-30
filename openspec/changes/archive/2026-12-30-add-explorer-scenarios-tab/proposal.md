# Proposal: Explorer «Сценарии» (Scenarios) tab

## Why

App Explorer already maps default apps read-only and can batch-explore them. Blind TalkBack users also need a **functional scenario tester**: enable/disable default (builtin) scenarios per app category, add custom prompt scenarios, and run them singly or in batch — so Vox can verify alarm/timer/messenger/browser flows safely and feed successful recipes into ActionMemory.

Scenarios must be visible in Settings (not only in code), with clear RU/EN titles, enable switches, and honest PASSED/FAILED/SKIPPED/UNSUPPORTED results.

## What Changes

1. **Scenario model + SQLite persistence** — `Scenario` (id, category, title, `BUILTIN`|`CUSTOM`, enabled, prompt/goal, optional ordered sub-steps, optional verifier, `mutating`, optional cleanup). Persist enabled flags and custom scenarios in `vox_local.db` (version bump + migration test). Builtin packs live in code, versioned, RU/EN.
2. **Builtin packs** — Clocks (detailed alarm/timer/stopwatch/worldclock with idempotent `set_toggle` + `AlarmGoalVerifier` + safe scroll). Other categories: small **safe non-sending** sets (open/search/compose-without-send, browser title, calendar today, media play/pause/next, maps search, weather read, Vox Tasks/Notes CRUD). No builtin send/call/purchase/post.
3. **Runner** — reuse batch infrastructure patterns (#71/#76): run one scenario, all enabled for one app, or all enabled across default apps sequentially. Results + anonymized shareable report. Successful runs MAY record ActionMemory recipes. Overlay Stop (#70) cancels immediately; mic off; no full-node TTS dump.
4. **Safety** — delete always confirms (dialog lists created/deleted artifacts). Delete only run-created artifacts (label/time); skip + report if unidentifiable. Mutating builtins always attempt cleanup. Custom prompts use normal ConfirmationGuard.
5. **UI** — Explorer tabs «Исследование | Сценарии»; compact ≤2-line rows + enable switch; edit bottom sheet; trash+confirm for custom; FAB `+` via `VoxQuickAddSheet`; per-app and global run actions; forest-green theme; TalkBack-friendly; RU/EN.

## Capabilities

- `app-explorer` (modify) — Scenarios tab, runner, reports, builtin packs
- Touches offline SQLite (`core-data`), ActionMemory feed, Overlay Stop cancel path, compact-list / i18n patterns (no new capability ids required)

## Impact

`:core-data` (DB v3 + scenario tables/store), `:app` (models, packs, runner session, Explorer UI, strings, Stop wiring, tests), `:feature-a11y` (reuse AlarmGoalVerifier / set_toggle / scroll; no new mutating explorer engine), `:core-debug` (redactor reuse). Release E2E stays deterministic (mocked). Parallel PR #77 (explorer recovery) may land first — rebase on `main` if needed.

## Out of scope

- Builtin scenarios that send messages/email, place calls, purchase, or post
- Replacing read-only exploration or Memory → Actions recipes UI
- Device emulator E2E for every clock OEM variant (unit fixtures + Device Verification Checklist instead)
