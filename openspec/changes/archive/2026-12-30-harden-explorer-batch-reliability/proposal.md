# Proposal: harden-explorer-batch-reliability

## Why

Device report from Xiaomi 17 / Android 16 / HyperOS after PR #71 batch App Explorer
showed unreliable single-app exploration and misleading statuses:

1. Clock failed with `empty_target_snapshot` (0 steps) — first snapshot taken before
   the target window was ready.
2. Steps ran at &lt;1 s each — no real UI settle between actions.
3. `recovery_exhausted` hit in 7–14 s for 7 apps — recovery gave up too early and
   did not BACK→relaunch with a clear budget.
4. `PARTIAL` / `COMPLETED` were ambiguous (e.g. COMPLETED with 0–1 steps and 0 recipes
   for Ottai / Ya.Weather).
5. Batch report omitted skipped apps, settle/recovery metrics, and per-status counts.

## What Changes

1. **Stable first snapshot** — after launch, wait until foreground package is the
   target **and** the snapshot is non-empty and stable (two consecutive same
   node-count hashes, or ~500–800 ms quiet), timeout ~5 s; one clean relaunch
   retry before `FAILED`.
2. **Settle waits** — after every explorer action, event-driven idle detection
   (min ~300 ms, max ~2.5 s); log `settleMs` / report `settle_avg_ms`.
3. **Recovery state machine** — detect leave (excluding SystemUI/IME/Vox overlay);
   BACK up to N while checking package; then relaunch to main; per-app recovery
   budget logs; never act on other apps; mark share/browser/permission exits as
   dead-end edges.
4. **Honest statuses** — `COMPLETED` | `BUDGET_REACHED` | `LOST_APP` |
   `NOTHING_TO_EXPLORE` (with reason hint) | `FAILED`. Never COMPLETED with 0–1
   steps and 0 recipes.
5. **Batch reporting** — `COMPLETED_WITH_ERRORS` when any app is FAILED/LOST_APP;
   per-status counts; skipped list with reasons; `settle_avg_ms` + `recoveries`;
   redactor unchanged (packages/categories/counts only).
6. **Step budget setting** — keep default ~30; expose 30/60/100 on explorer screen;
   note that `BUDGET_REACHED` apps can be re-run with a larger budget.

Constraints unchanged: read-only, mic off, #70 overlay Stop cancels batch,
no TTS of nodes, a11y death → INTERRUPTED without auto-restart.

## Capabilities

- `app-explorer` (MODIFIED) — engine settle/first-snapshot/recovery, statuses,
  batch aggregation, report fields, step-budget setting

## Impact

`:feature-a11y` (engine + settle + classifier + tests), `:app` (batch session,
formatter, UI strings, prefs). Unit fixtures reproduce the Xiaomi report shape.
Do not merge without green `openspec validate --strict`,
`lintDebug` / `testDebugUnitTest` / `assembleDebug`, and `releaseE2eSmokeTest` ×2.
