# Proposal: add settled navigation, selectors, and wait_for

## Why

After every `ui_action` / `open_app` / `open_url`, the ReAct agent typically burns an extra LLM step on `read_screen` just to learn whether the tap landed and what the UI looks like now. Node ids from distilled trees are also ephemeral, so targeting by id alone is brittle across list scrolls and window changes. Blind polling via repeated `read_screen` is noisy and slow for loading screens and app launches.

## What Changes

1. **Settled post-action screen + delivery verdict** — after `ui_action`, `open_app`, and `open_url`, wait briefly for the UI to settle (modes `normal` / `fast` / `none`), then return `outcome` (`sent` | `not_sent` | `unknown`), `window_changed`, `app_changed`, and a compact distilled `screen` (same format as `read_screen`, skipping Vox's overlay). Abort settle immediately on pause/cancel.
2. **`wait_for` tool** — poll until a target text / selector field / foreground package appears (bounded timeout, immediate exit on match / timeout / pause / cancel), returning `matched`, `elapsed_ms`, `package_name`, optional `matched_node_id`, and `screen`.
3. **Structured `UiNodeSelector` + `scroll_until_text`** — `ui_action` accepts either existing `node`/`node_id` or a semantic `selector` (text / text_contains / content_desc / resource_id / class_name / clickable_only / index). New action `scroll_until_text` / `scroll_until` scrolls until a match (or end-of-list / pause).
4. **Stale screen compaction** — `AgentOrchestrator` / `ScreenHistoryCompactor` also compact older embedded `screen` payloads from `ui_action` / `wait_for` / `open_app` / `open_url` tool results so long 100-step runs stay lean.
5. **System prompts (RU/EN)** — instruct the model to prefer returned settled screens, `wait_for`, and selectors / `scroll_until_text` instead of redundant `read_screen` loops.

## Non-goals

- No changes to `ActionHighlightOverlay.kt` (parallel PR).
- No weakening of TalkBack coexistence, `ConfirmationGuard`, `StallDetector`, or `AppNavigationRecovery`.

## Capabilities

- `agent-tools` — tool schemas, prompts, compaction, stall compatibility
- `accessibility-snapshot` — selector matching, settle waiter, scroll-until policy

## Impact

Behavior of `ui_action`, `open_app`, `open_url`, new `wait_for`, ReAct history compaction, and system prompts. Release E2E stays deterministic (mocked LLM, no emulator sleeps beyond existing patterns).
