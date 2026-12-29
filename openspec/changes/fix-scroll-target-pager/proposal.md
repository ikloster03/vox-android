# Proposal: fix-scroll-target-pager

## Why

On Vox 0.25.0 (Xiaomi 17 / HyperOS / `com.android.deskclock`), after a successful
`set_alarm` the agent needed to **scroll the alarm list** on the «Будильник» tab.
Instead it **switched tabs** (Alarm → World clock / Stopwatch / Timer).

Root cause: `ui_action` scroll-without-node picks
`ScreenDistiller.largestScrollableNodeId` (largest visible area) and then
`ACTION_SCROLL_FORWARD` / `BACKWARD`. On Xiaomi Clock the largest scrollable is the
horizontal tab `ViewPager` / `ViewPager2`, so FORWARD means **next tab**, not
list scroll. ViewPager2 also exposes its internal `RecyclerView`, which has the same effect.
Explicit node ids and replayed action recipes used the same FORWARD action.

## What Changes

1. **Vertical scroll target selection** — prefer the innermost vertically scrollable
   container (RecyclerView / ListView / ScrollView / NestedScrollView, CollectionInfo
   row-heavy, tall aspect). Exclude ViewPager / ViewPager2 / HorizontalScrollView /
   TabLayout and nodes that are horizontal-only (columnCount > rowCount, LEFT/RIGHT
   actions only).
2. **Directional scroll actions** — prefer `ACTION_SCROLL_DOWN` / `UP` (API 23+) over
   FORWARD / BACKWARD; vertical `dispatchGesture` swipe inside the chosen list bounds
   (avoid top/bottom 15%, no horizontal component) as fallback.
3. **Post-scroll tab verification** — fingerprint the selected tab (or title) before
   and after. If the tab/page changed: restore the previous tab, log
   `scroll changed tab — reverted`, exclude that node as a scroll target for this
   screen, try the next candidate (bounded retry, no loops).
4. **Diagnostics** — log chosen target class, bounds, direction, method
   (action vs gesture).
5. **OpenSpec + tests** — Xiaomi Clock alarm-tab fixture; ViewPager+RecyclerView,
   horizontal-only rejection, tab-revert, directional preference.

## Capabilities

- `accessibility-snapshot` (MODIFIED) — vertical scroll target policy, tab fingerprint,
  directional scroll + gesture geometry
- `agent-tools` (MODIFIED) — scroll-without-node uses vertical innermost target, not
  largest area; tab-change restore contract

## Impact

`:feature-a11y` (`ScrollTargetPolicy`, `ScreenDistiller`, `VoxAccessibilityService`),
`:app` (`AssistRuntime`, `CommandTestScreen`), `:core-agent` (prompt / tool copy).
Do not merge without green `openspec validate --strict`, unit/lint/assemble, and
`releaseE2eSmokeTest` ×2. Device Verification Checklist required on the PR.
