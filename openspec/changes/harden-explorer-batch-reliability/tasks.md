# Tasks: harden-explorer-batch-reliability

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-explorer`
- [x] `openspec validate harden-explorer-batch-reliability --strict`

## 2. Engine: first snapshot + settle + recovery (`:feature-a11y`)
- [x] Stable first-snapshot wait (target pkg + non-empty + hash/quiet) + one relaunch retry
- [x] Event-driven settle after every action (min ~300 ms, max ~2.5 s); expose settleMs
- [x] Recovery: leave detect → BACK×N → relaunch → LOST_APP; never act on foreign apps
- [x] Dead-end external edges (share / browser / permission) not revisited
- [x] Per-app recoveries + settle_avg_ms on draft
- [x] Unit tests: settle (fake clock), first-snapshot+relaunch, recovery SM

## 3. Honest statuses (`:feature-a11y` + `:app`)
- [x] Statuses: COMPLETED | BUDGET_REACHED | LOST_APP | NOTHING_TO_EXPLORE | FAILED
- [x] NOTHING_TO_EXPLORE reason hints; never COMPLETED with 0–1 steps / 0 recipes
- [x] Map legacy PARTIAL for stored maps; batch app statuses aligned
- [x] Unit tests for all 5 statuses (incl. Ottai/Weather → NOTHING_TO_EXPLORE)

## 4. Batch report + aggregation (`:app`)
- [x] COMPLETED_WITH_ERRORS when any FAILED/LOST_APP; per-status counts
- [x] Skipped list in report with reasons (vox_self, not_assigned, …)
- [x] Fields settle_avg_ms + recoveries; redaction preserved
- [x] Fixture reproducing Xiaomi 15-app report shape
- [x] Unit tests: aggregation, skipped list, redaction

## 5. Step budget setting (UI)
- [x] Pref + explorer screen control 30/60/100 (default 30)
- [x] Wire into single-app + batch ExplorerConfig.maxSteps
- [x] Report note that BUDGET_REACHED can re-run with larger budget

## 6. Verification
- [x] `openspec validate harden-explorer-batch-reliability --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
- [x] PR vs main with Device Verification Checklist (DO NOT merge)
