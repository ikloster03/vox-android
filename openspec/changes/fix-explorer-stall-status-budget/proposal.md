# Proposal: fix-explorer-stall-status-budget

## Why

Device report from Xiaomi 17 / HyperOS after explorer harden (#76) still showed
three reliability bugs:

1. Ottai CGM (`com.ottai.seas`) stopped as `TIMEOUT` / `detail=stall` after ~15 s —
   live glucose text, charts and timers made settle/stall fingerprints churn or
   look like “no progress”.
2. `TIMEOUT` leaked into the batch report and UI, outside the agreed status set
   (`COMPLETED | BUDGET_REACHED | LOST_APP | NOTHING_TO_EXPLORE | FAILED`). Batch
   stayed `COMPLETED` despite a stalled app.
3. With step limit 30, apps reported `steps=31` / `32` — recovery/unwind actions
   counted after the budget check.

## What Changes

1. **Structural fingerprint** — stall, settle, and screen-progress signatures
   ignore volatile content: numeric/time-like text, chart/graph nodes,
   `liveRegion` nodes, progress bars. Base on class / viewId /
   clickable+scrollable layout. Settle still caps at max wait and proceeds.
   Progress = new structural screen or new recipe, not text churn.
2. **Status consistency** — time budget → `BUDGET_REACHED`
   (`detail=time_budget_reached`); genuine stall → `FAILED` (`detail=stall`).
   Remove `TIMEOUT` from enum / report / UI. Batch → `COMPLETED_WITH_ERRORS`
   when any app is `FAILED` or `LOST_APP`.
3. **Step budget** — enforce `steps <= limit` before each exploration action;
   count recovery backs/relaunches as `recoverySteps` (reported separately,
   not against the step budget).

Constraints unchanged: read-only explorer, mic off, #70 overlay Stop cancels
batch. Keep the diff small (Scenarios tab lands in parallel).

## Capabilities

- `app-explorer` (MODIFIED) — structural fingerprint, statuses, step/recovery
  accounting, batch aggregation

## Impact

`:feature-a11y` (fingerprint helper, settle, engine, classifier, a11y flags),
`:app` (batch session/driver/models/formatter/UI). Unit fixtures: Ottai-like
volatile UI, aggregation, step budget. Gates: `openspec validate --strict`,
`lintDebug` / `testDebugUnitTest` / `assembleDebug`, `releaseE2eSmokeTest` ×2.
