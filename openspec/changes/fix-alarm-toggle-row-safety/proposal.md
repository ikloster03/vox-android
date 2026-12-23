# Proposal: harden alarm/list toggle targeting and ActionMemory replay

## Why

On Xiaomi HyperOS Clock (`com.android.deskclock`), «Отмени будильник на 16:30» turned off other alarms (including recurring `12:00`). Diagnostics show two failures:

1. **Stale ActionMemory replay** clicked ambiguous «Включено»/list controls without row disambiguation, then a broken heal still incremented `successCount`.
2. **LLM `ui_action` click-by-id** rematched the first same-label toggle in DFS order (ignoring the selected node’s bounds/`row`), so the recurring alarm’s sheet «Отключен насовсем» was confirmed.

PR #41 added `"row"` for Switch/CheckBox and prompt hints, but MIUI `SlidingButton` / generic `desc=Будильник`, container list grouping, strict id rematch, and ActionMemory `rowContext` were still missing.

## What Changes

1. **`read_screen` row context** — attach `"row"` for any `checkable`, SlidingButton/Toggle/CompoundButton/Switch/CheckBox, and duplicated clickable labels; prefer RecyclerView/ListView item containers, Y-band only as fallback; keep `checked` state.
2. **Strict click rematch** — resolve `ui_action` `node` id with bounds-aware rematch; never pick the first identical label across rows; stale/missing id → error + re-`read_screen`; log target `row` in diagnostics.
3. **ActionMemory** — persist `rowContext` on list/toggle clicks; abort replay before any click when ambiguous and `rowContext` is missing/non-unique; do not heal/`ok++` after unsafe LLM recovery; migrate/invalidate `{recipient}:digits` and legacy unsafe toggle recipes on load.
4. **Prompt guardrails (RU/EN)** — never toggle a row whose `row` ≠ requested target; verify destructive sheets («Отключен насовсем») belong to that item or Back/Cancel.

## Impact

- Capabilities: `accessibility-snapshot`, `action-memory`, `agent-tools`
- Risk: slightly fewer ActionMemory auto-replays (safe abort → LLM) until recipes re-learn with `rowContext`
- Verification: unit tests + `lintDebug` / `testDebugUnitTest` / `assembleDebug` + `releaseE2eSmokeTest` ×2
