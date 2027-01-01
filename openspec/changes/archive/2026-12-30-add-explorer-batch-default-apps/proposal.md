# Proposal: Explore all default apps sequentially

## Why

App Explorer already maps one installed app read-only. Users who configured «Приложения по умолчанию» want one action that walks every assigned default app in sequence — with progress TTS for TalkBack, a combined anonymized summary, and HyperOS-safe lifecycle (no auto-resume after kill).

Overlay Stop UI is **not** part of this change: it ships in `openspec/changes/add-overlay-stop-button/` (PR #70, `VoxActionStop` / `ActionStopOverlay`). This change only fans batch cancellation into that single cancel path.

## What Changes

1. **Batch default-apps exploration** — Settings «Исследователь приложений» gains «Исследовать все приложения по умолчанию»: confirmation with queue list/count/ETA → sequential read-only runs via the existing `AppExplorerEngine` budgets → per-app maps saved as today → combined shareable redacted summary. Queue from `DefaultAppsStore` (category order, unique packages); skip Vox Tasks/Notes, unassigned, uninstalled, non-launchable (log reasons). Failures continue; cancel / a11y death end the batch as CANCELLED / INTERRUPTED with partial summary, no auto-restart. Mic stays off.
2. **Wire batch into #70 Stop** — `ActionAutomationHooks.onStopRequested` (owned by PR #70) also stops `AppExplorerBatchSession` immediately as CANCELLED with partial summary. No second Stop window.

## Capabilities

- `app-explorer` (modify) — batch queue, sequential runner, progress TTS, summary/share, cancel/interrupt via #70 Stop
- Overlay Stop capability: see `add-overlay-stop-button` / `action-transparency` (PR #70) — not duplicated here

## Impact

`:app` (queue policy, batch session, Settings UI, summary export, strings, `OverlayStopDispatcher`, tests), `:feature-a11y` (disconnect hook), `:core-agent` (reuse `StallDetector`), `:core-debug` (reuse `SelfCheckRedactor`). Release E2E stays deterministic.
