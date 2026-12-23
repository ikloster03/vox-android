# Proposal: Goal-driven execution engine (PR #1)

## Why

Long multi-step device tasks (alarms, mail, chat sends) currently run a short ReAct loop (10 steps) without an explicit completion criterion, keep every `read_screen` snapshot in the LLM context, and can loop forever on identical UI clicks. Incomplete runs can still look “successful” to ActionMemory / Plan. Users need honest finalization, resumable step budgets, and compact progress so 30–100 step workflows stay reliable.

## What Changes

1. **Goal + completion criteria + progress** — at the start of multi-step / device-action turns the agent formulates a final goal, explicit completion criteria, and concise progress via `update_progress` / `TaskProgressTracker`. Only current progress + the latest screen snapshot stay full in the LLM message list; earlier `read_screen` results are compacted to one-line stale placeholders.
2. **100-step budget + interactive +100** — default ReAct limit rises to 100 (injectable for tests). Exhaustion without completion does **not** save ActionMemory (`ok=1`) and does **not** mark the plan COMPLETED; instead asks the user to continue (+100) or decline (clear pending state).
3. **StallDetector** — stops early on 3 identical consecutive tool calls or 4 consecutive `ui_action` steps with no screen fingerprint change / repeated errors; honest localized failure with likely cause; no ActionMemory success.
4. **Native `compose_email`** — `ACTION_SENDTO` `mailto:` with optional subject/body, preferred `DefaultAppCategory.MAIL` package; prompt prefers `compose_email` and screen-first follow-ups without re-`open_app` when the app is already visible.

## Capabilities

- `agent-tools` (modify) — ReAct budget, progress, compaction, stall, compose_email, continuation

## Impact

`:core-agent` (orchestrator, tools, prompts, new helpers), `:app` (EmailComposer wiring, session ActionMemory/Plan gates). Release E2E stays mocked/deterministic. Explorer / screenshot-vision fallbacks are out of scope for PR #1.
