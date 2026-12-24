## ADDED Requirements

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
