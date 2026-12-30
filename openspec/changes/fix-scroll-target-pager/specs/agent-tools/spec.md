## MODIFIED Requirements

### Requirement: ui_action Scroll Without Node Picks Scrollable Container
When `ui_action` scroll / scroll_down / scroll_up (or equivalent direction) omits
`node`, the tool MUST NOT return `error: node required`. It MUST pick a vertical
scroll target via scroll-target policy (innermost list; no horizontal pagers/tabs)
and scroll directionally. Missing vertical targets MAY fail clearly. Tab/page
changes after scroll MUST revert, exclude that node, and bounded-retry.

#### Scenario: scroll without node on a list screen
- **WHEN** the agent calls `ui_action` with `action=scroll` and no `node` on a
  screen that has a vertical list inside a tab pager
- **THEN** Vox scrolls the vertical list (not the pager) and returns a
  human-readable success (or a scroll failure if none/unavailable)

#### Scenario: scroll without node does not switch Clock tabs
- **WHEN** Xiaomi / HyperOS Clock (`com.android.deskclock`) shows the Alarm tab
  with a ViewPager and an alarm RecyclerView, and the agent scrolls down without
  `node`
- **THEN** the Alarm tab remains selected and the alarm list scrolls

## ADDED Requirements

### Requirement: Scroll Tool Copy Mentions Vertical List Target
Tool descriptions and system prompts (RU and EN) SHALL describe scroll-without-node
as selecting a **vertical list/scroll container** (not merely the largest
scrollable area), and SHALL NOT instruct the model that the largest scrollable
node is always used.

#### Scenario: Prompt and tool schema
- **WHEN** the agent reads `ui_action` description / system prompt scroll guidance
- **THEN** the text refers to a vertical list/scroll target, not “largest
  scrollable” alone
