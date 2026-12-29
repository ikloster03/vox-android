## ADDED Requirements

### Requirement: Vertical Scroll Target Selection
For up/down scroll-without-node and scroll-until, the accessibility layer SHALL
prefer the innermost vertically scrollable container in the visible content area.
It MUST use CollectionInfo, list/scroll class names, and bounds aspect, and MUST
exclude horizontal pagers and tab strips (ViewPager, ViewPager2,
HorizontalScrollView, TabLayout, column-heavy CollectionInfo, LEFT/RIGHT-only).

#### Scenario: ViewPager wrapping a RecyclerView
- **WHEN** the distilled tree has a full-screen horizontal `ViewPager`/`ViewPager2`
  and an inner `RecyclerView` of alarms
- **THEN** scroll-down/up selects the `RecyclerView`, not the pager

#### Scenario: Horizontal-only pager rejected
- **WHEN** the only scrollable node is a horizontal pager / strip (class or
  CollectionInfo / LEFT-RIGHT-only actions)
- **THEN** it is not chosen as a vertical scroll target

#### Scenario: Innermost vertical container wins
- **WHEN** an outer vertical `ScrollView` fully contains an inner `RecyclerView`
  that is also scrollable
- **THEN** the inner `RecyclerView` is preferred

#### Scenario: Explicit pager target is redirected
- **WHEN** `ui_action` scroll or a replayed action recipe names a horizontal pager
- **THEN** the vertical list inside that pager is scrolled instead

### Requirement: Directional Scroll Actions And Vertical Gesture
Vertical scroll SHALL prefer `ACTION_SCROLL_DOWN` / `UP` (API 23+) over
`FORWARD` / `BACKWARD`. Gesture fallback MUST be a strictly vertical swipe inside
the chosen list bounds with top/bottom 15% margins and no horizontal component.
Diagnostics MUST log target class, bounds, direction, and method (action|gesture).

#### Scenario: Directional action preferred
- **WHEN** the target exposes both `ACTION_SCROLL_DOWN` and `ACTION_SCROLL_FORWARD`
- **THEN** scroll-down uses `ACTION_SCROLL_DOWN`

#### Scenario: Vertical gesture geometry
- **WHEN** semantic scroll actions fail on a vertical list with valid bounds
- **THEN** the fallback swipe stays inside the list bounds, uses 15% vertical
  margins, and has equal start/end X

### Requirement: Scroll Tab-Change Detection And Revert
Before and after a vertical scroll, the layer SHALL fingerprint the selected tab
(selected/checked tab-strip node or screen title). On tab/page change it MUST
restore the previous tab, log `scroll changed tab — reverted`, exclude that node
as a scroll target for this screen, and try the next candidate within a bounded
retry (no infinite loop).

#### Scenario: Accidental pager scroll reverts tab
- **WHEN** a scroll attempt changes the selected tab fingerprint
- **THEN** Vox restores the previous tab, excludes that scroll target, and may
  retry another candidate within a fixed bound

#### Scenario: Stable tab keeps success
- **WHEN** scroll moves list content and the tab fingerprint is unchanged
- **THEN** the scroll is treated as successful (no revert)
