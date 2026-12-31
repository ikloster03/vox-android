# accessibility-snapshot Specification

## Purpose

Accessibility tree snapshot helpers for durable node identity, list toggles, and row disambiguation.

## Requirements

### Requirement: Row Context For Ambiguous List Controls
`read_screen` / `ScreenDistiller` JSON SHALL include an optional compact `"row"` string on ambiguous list controls (checkable widgets and clickable peers with empty, generic, or duplicated labels). `"row"` MUST come from neighboring nodes in the same horizontal band, exclude the control’s own text/desc, and stay within ~80–100 characters. Unique non-generic text controls MUST omit `"row"`.

#### Scenario: Alarm list switches share On/Off labels
- **WHEN** the clock alarms list shows switches labeled «Включено» next to distinct times `11:30` and `16:30`
- **THEN** each switch node in the distilled JSON has a distinct `"row"` containing its row’s time/label text (e.g. `11:30` vs `16:30`) and not the generic On/Off label alone

#### Scenario: Unique labeled button has no row
- **WHEN** a clickable button has a unique non-generic label (e.g. «Отправить») and no duplicate peers
- **THEN** the distilled node omits `"row"`

### Requirement: Container And Toggle Class Row Context
`read_screen` SHALL attach `"row"` for checkable toggles (including MIUI
`SlidingButton`), toggle widget classes, and duplicated clickable labels. Prefer
list-item container labels over Y-band neighbors; keep `checked` on checkable
nodes and on toggle-class nodes when `isChecked` or On/Off `stateDescription` is
available; omit `"row"` on unique non-generic controls.

#### Scenario: MIUI SlidingButton alarm rows
- **WHEN** HyperOS Clock shows two alarm rows with identical «Будильник»/«Включено»
  toggles next to `12:00` and `16:30`
- **THEN** each toggle has a distinct `"row"` with its own time and includes `checked`

#### Scenario: Container grouping preferred over Y-band
- **WHEN** toggles sit in distinct `RecyclerView` item containers
- **THEN** `"row"` comes from labels inside the same item container

#### Scenario: Xiaomi Clock list exposes checked per row
- **WHEN** the Alarm tab lists `12:00` ON and `13:30` OFF
- **THEN** distilled JSON includes `checked:true` for `12:00` and `checked:false`
  for `13:30`

### Requirement: Click By Node Id Is Bounds-Strict
`ui_action` click-by-`node` MUST rematch the snapshot target by bounds/`row`, never the first same-label peer. Missing id MUST error and ask for `read_screen` again. Diagnostics MUST log `"row"` when present.

#### Scenario: Duplicate labels keep the intended row
- **WHEN** the agent clicks the `16:30` toggle id while `12:00` shares the same label
- **THEN** the live click targets `16:30`, not the first DFS/`findFirstByText` hit

#### Scenario: Stale node id fails closed
- **WHEN** the requested distilled id is absent from the current snapshot
- **THEN** `ui_action` errors without clicking a same-label peer

### Requirement: Structured UiNodeSelector Matching
The accessibility layer SHALL provide pure-Kotlin `UiNodeSelector` matching against distilled nodes. Identifying fields (`text`, `textContains`, `contentDesc`, `resourceId`, `className`) are optional individually but at least one MUST be set when resolving. Optional `clickableOnly` and 0-based `index` (default 0) disambiguate.

#### Scenario: Exact text match is case-insensitive
- **WHEN** a selector has `text="Send"` and a node has spoken text `send`
- **THEN** the matcher selects that node (subject to index)

#### Scenario: Substring text_contains
- **WHEN** a selector has `text_contains="Alarm"` and a node text is `Alarm 16:30`
- **THEN** the matcher selects that node

#### Scenario: Resource id suffix match
- **WHEN** a selector has `resource_id="send_btn"` and a node `viewId` is `com.app:id/send_btn` or distilled `send_btn`
- **THEN** the matcher selects that node

#### Scenario: Class name suffix match
- **WHEN** a selector has `class_name="Button"` and a node class is `android.widget.Button` or distilled `Button`
- **THEN** the matcher selects that node

#### Scenario: clickableOnly filters non-clickable
- **WHEN** `clickable_only=true` and a matching text node is not clickable
- **THEN** that node is excluded

#### Scenario: Index disambiguates duplicates
- **WHEN** two nodes match `text_contains="Alarm"` and `index=1`
- **THEN** the matcher returns the second match (0-based)

#### Scenario: No match returns null
- **WHEN** no node satisfies the selector
- **THEN** the matcher returns null / empty and no click is attempted via that selector

### Requirement: Screen Settle Policy And Waiter
`feature-a11y` SHALL provide `ScreenSettlePolicy` / `ScreenSettleWaiter` with modes `normal`, `fast`, and `none`. Settle MUST abort immediately on pause or cancellation and SHALL report window/app change via pre/post signatures.

#### Scenario: Normal settle bounds
- **WHEN** settle mode is `normal` and the tree stabilizes quickly
- **THEN** the waiter returns within ≈900–1200ms max after a quiet period

#### Scenario: Fast settle bounds
- **WHEN** settle mode is `fast`
- **THEN** the waiter returns within ≈350–500ms max

#### Scenario: Pause aborts settle
- **WHEN** pause/cancel becomes true during settle
- **THEN** the waiter exits immediately without waiting for the remaining quiet period

#### Scenario: None skips wait
- **WHEN** settle mode is `none`
- **THEN** no settle delay runs

#### Scenario: Change flags from signatures
- **WHEN** pre/post package or tree signatures differ
- **THEN** `app_changed` / `window_changed` reflect that delta

### Requirement: Scroll Until Text Policy
A pure scroll-until helper SHALL check the current screen first, then scroll step-by-step with settle between steps, stopping on match, end-of-list (unchanged signature), max scrolls (default 5, clamped 1..10), or pause/cancel.

#### Scenario: Already visible
- **WHEN** the target text is on the first screen
- **THEN** zero scrolls are performed and `matched=true`

#### Scenario: Match after N scrolls
- **WHEN** the target appears after two settled scrolls
- **THEN** scrolling stops with `matched=true` and `scrolls_performed=2`

#### Scenario: End of list
- **WHEN** scrolls no longer change the screen signature before the target appears
- **THEN** scrolling stops with `matched=false`

#### Scenario: Pause aborts scroll-until
- **WHEN** pause/cancel is signaled mid-scroll-until
- **THEN** the helper exits immediately

### Requirement: Explicit error when Accessibility service is disconnected
When Android Settings list Vox Accessibility as enabled but `VoxAccessibilityService` is not bound (`instance == null`), `read_screen`, `wait_for`, and `ui_action` MUST return a clear, actionable error telling the agent/user that the Accessibility service disconnected (e.g. after a crash or system restart) and needs to be toggled off/on in Accessibility settings. They MUST NOT silently return an empty screen `[]` in that disconnected state.

#### Scenario: read_screen while service unbound
- **WHEN** Settings still show Accessibility enabled but the service instance is null
- **THEN** `read_screen` returns an error (not `Ok("[]")`) that mentions disconnection / rebound

#### Scenario: wait_for while service unbound
- **WHEN** `wait_for` runs with no live service instance
- **THEN** the tool returns an actionable A11y-disconnected error

#### Scenario: open_url without live A11y still opens the browser
- **WHEN** `open_url` runs successfully but Accessibility is not bound
- **THEN** the browser/URL still opens and the tool result’s human message states that the page was opened but the screen could not be read because Accessibility is inactive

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

### Requirement: Idempotent Toggle Set Via ui_action
`ui_action` SHALL accept actions `set_toggle` and `ensure_checked` with a desired
boolean `checked`. The tool MUST resolve the row switch, read checked state before
acting, click only when current ≠ desired, re-read after settle, and return
`before`, `after`, `desired`, `verified`, and `clicked`.

#### Scenario: Already ON — no click
- **WHEN** `set_toggle` targets the `13:30` alarm switch with `checked=true` and
  the live node is already checked
- **THEN** no click is performed, `clicked=false`, `verified=true`, and
  `before=after=true`

#### Scenario: OFF then enable verified
- **WHEN** `set_toggle` targets `13:30` with `checked=true` and the switch is OFF
- **THEN** exactly one click runs, post-settle `after=true`, and `verified=true`

#### Scenario: Click does not change state
- **WHEN** a click is attempted but post-settle `after` still differs from desired
- **THEN** `verified=false` and the tool result MUST NOT claim success

### Requirement: Toggle Anti-Flap Guard
Within a single user task, if the same toggle row identity has been flipped ≥2
times, further flip attempts MUST be blocked, diagnostics MUST log
`toggle flap blocked`, and the tool MUST force a re-read / verification instead
of oscillating.

#### Scenario: Third flip blocked
- **WHEN** the `13:30` switch was flipped twice already in the current task and
  another toggle click/`set_toggle` would flip it again
- **THEN** the action is refused with `toggle flap blocked` and no additional click

### Requirement: Click Occlusion And Bottom Chrome Refusal
`ui_action` click / `set_toggle` MUST NOT tap a switch that is invisible or
covered by a FAB, navigation bar, later sibling, or higher window. The tool MAY
scroll the row into view once before refusing. `set_toggle` MUST NOT resolve to
a navigation tab.

#### Scenario: FAB overlapping row switch
- **WHEN** a FAB overlaps the bottom alarm row’s switch bounds
- **THEN** the switch is scrolled into view or refused, and the FAB is not tapped

#### Scenario: Bottom tab is not an alarm toggle
- **WHEN** `set_toggle` is given a navigation tab, or a switch sits under the tab bar
- **THEN** the click is refused and the tool asks for `read_screen` again

#### Scenario: Intentional tab click
- **WHEN** the model clicks the «Таймер» tab directly
- **THEN** the tab click is allowed

### Requirement: Consistent Human Label For Toggle Steps
TTS step speech and the action overlay highlight label for a toggle/set_toggle
MUST use the same human phrase, preferring the row time over generic
On/Off/Будильник/Отключено.

#### Scenario: Overlay matches spoken
- **WHEN** `set_toggle` enables the `13:30` row
- **THEN** both TTS and overlay use the same phrase containing `13:30`

### Requirement: No Idle Periodic Snapshots
Event-driven accessibility tree distillation (`scheduleDistill` on window
state/content changes) SHALL run only while a task, App Explorer, or Scenario run
is active (via `ActionAutomationHooks`), or when a caller
requests an on-demand snapshot (`currentScreenJson` / `currentDistilledNodes` /
explorer snapshot). When idle, continuous `TYPE_WINDOW_CONTENT_CHANGED` events
MUST NOT trigger background distill logs or work.

#### Scenario: Idle Telegram does not distill
- **WHEN** no agent/explorer/scenario execution is running and Telegram emits
  content-change events
- **THEN** `scheduleDistill` does not run and no idle `snapshot pkg=` debug spam is produced

#### Scenario: Active run still debounces distill
- **WHEN** execution is running and a window content change arrives
- **THEN** distillation is scheduled with the existing debounce

#### Scenario: On-demand read still works idle
- **WHEN** a tool or scenario requests `currentDistilledNodes` while idle
- **THEN** a fresh distill still occurs for that call
