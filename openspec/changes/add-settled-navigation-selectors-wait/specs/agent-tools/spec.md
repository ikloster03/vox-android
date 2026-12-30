## ADDED Requirements

### Requirement: Post-Action Settled Screen And Delivery Verdict
SAFE tools `ui_action`, `open_app`, and `open_url` SHALL return `outcome` (`sent` | `not_sent` | `unknown`), `window_changed`, `app_changed`, and — when `settle` ≠ `none` and not paused — a compact distilled `screen` (same format as `read_screen`, skipping Vox overlay). Optional `settle`: `normal` (default), `fast`, `none`.

#### Scenario: Click returns settled screen without extra read_screen
- **WHEN** `ui_action` click finds the node and dispatches the gesture
- **THEN** the result includes `outcome=sent`, change flags, and settled `screen`

#### Scenario: Missing target is not_sent
- **WHEN** `ui_action` targets a missing node/selector and no coordinate fallback applies
- **THEN** `outcome` is `not_sent` and no false success is claimed

#### Scenario: Ambiguous fallback is unknown
- **WHEN** the action path is ambiguous (e.g. unclear dispatch result)
- **THEN** `outcome` is `unknown`

#### Scenario: open_app reports app_changed
- **WHEN** `open_app` launches another package and settle completes
- **THEN** the result includes `app_changed` and settled `screen` when settle ≠ `none`

#### Scenario: open_url includes verdict fields
- **WHEN** `open_url` completes with settle ≠ `none`
- **THEN** the result includes `outcome`, change flags, and settled `screen`

### Requirement: ui_action Accepts Structured Selector
`ui_action` SHALL accept either existing `node` / `node_id` OR a semantic `selector` (nested object or flat fields) with full backward compatibility. The JSON schema MUST document selector fields.

#### Scenario: Selector click without node id
- **WHEN** the LLM calls `ui_action` with `action=click` and `selector.text_contains="Отправить"` (no `node`)
- **THEN** the tool resolves a matching distilled node and attempts the click

#### Scenario: Flat selector fields
- **WHEN** the LLM passes flat `text_contains` / `resource_id` without a nested `selector` object
- **THEN** the tool builds an equivalent selector and resolves the node

#### Scenario: Legacy node id still works
- **WHEN** the LLM calls `ui_action` with `action=click` and `node=27`
- **THEN** behavior matches the existing rematch / bounds-strict click path

### Requirement: ui_action scroll_until_text
`ui_action` SHALL support `action=scroll_until_text` (alias `scroll_until`) with target via `text` / `text_contains` / `selector`, `direction` (`down` default | `up`), and `max_scrolls` (default 5, clamped 1..10). Results include `outcome`, `matched`, `scrolls_performed`, optional `matched_node_id`, change flags, and settled `screen`.

#### Scenario: Match after scrolls
- **WHEN** the target appears after two settled scrolls
- **THEN** the result has `matched=true`, `scrolls_performed=2`, and includes the settled screen

#### Scenario: Already on screen
- **WHEN** the target is visible before any scroll
- **THEN** `scrolls_performed=0` and `matched=true`

### Requirement: wait_for Tool
The registry SHALL include SAFE `wait_for` with optional `package_name`, selector fields (`text` / `text_contains` / `content_desc` / `resource_id`), and `timeout_ms` (default 5000, clamped 500..10000). It polls ≈200–250ms and exits immediately on match, timeout, pause, or cancel. Return: `{ matched, elapsed_ms, package_name, matched_node_id?, screen }`.

#### Scenario: Delayed match
- **WHEN** the target text appears after ~600ms within timeout
- **THEN** `wait_for` returns `matched=true` with elapsed_ms near appearance and a compact `screen`

#### Scenario: Package match
- **WHEN** `package_name` is set and that package becomes foreground
- **THEN** `matched=true` even without a node selector

#### Scenario: Timeout
- **WHEN** the target never appears before timeout
- **THEN** `matched=false` and the latest `screen` is still returned

#### Scenario: Pause aborts wait_for
- **WHEN** the user pauses during `wait_for`
- **THEN** the tool exits immediately without waiting for the remaining timeout

### Requirement: Compact Embedded Screens From Navigation Tools
`ScreenHistoryCompactor` / `AgentOrchestrator` SHALL compact older embedded `screen` payloads inside prior `ui_action`, `wait_for`, `open_app`, and `open_url` results like stale `read_screen` snapshots, keeping only the latest full screen among these sources.

#### Scenario: Prior ui_action screen becomes stale
- **WHEN** history contains an earlier `ui_action` result with a full `screen` and a newer navigation-tool or `read_screen` screen
- **THEN** the earlier embedded screen is replaced by a one-line stale placeholder

#### Scenario: wait_for screen is compacted
- **WHEN** an older `wait_for` result embeds a full `screen` and a newer one arrives
- **THEN** the older embedded screen is compacted

### Requirement: Prompt Prefers Settled Screen Wait And Selectors
RU and EN system prompts SHALL tell the model that navigation tools already return settled `screen` + verdict flags (avoid redundant immediate `read_screen`), prefer `wait_for` for loads/dialogs/launches, use `selector` when ids may shift, and use `scroll_until_text` for lists. `StallDetector`, `ConfirmationGuard`, and `AppNavigationRecovery` MUST stay compatible (`wait_for` is stall-exempt for identical-call streaks).

#### Scenario: Prompt mentions wait_for and selectors
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions settled post-action screens, `wait_for`, semantic selectors, and `scroll_until_text`

#### Scenario: wait_for does not trip identical-call stall alone
- **WHEN** the model calls `wait_for` repeatedly while observing
- **THEN** `StallDetector` does not treat it as an identical-call stall (observation-exempt)
