## ADDED Requirements

### Requirement: Action recipe auto-record on successful UI tasks
The system SHALL persist an `ActionRecipe` after a successful multi-step UI task (≥1 `open_app`/`ui_action`), excluding paused, cancelled, failed, or destructive-delete runs.

#### Scenario: Successful multi-step UI task is persisted
- **WHEN** a non-destructive UI task finishes with ≥1 successful UI step and no pause/cancel/error
- **THEN** `ActionMemoryStore` upserts a recipe with stable selectors, slots, `successCount++`, `failCount = 0`, and `lastUsedAt`

#### Scenario: Destructive or failed runs are not saved
- **WHEN** the run includes destructive delete, is paused/cancelled, or ends with an agent error
- **THEN** no new recipe is written for that run

### Requirement: Stable selectors and slot parameterization
Each recorded `ui_action` MUST store an `ActionNodeSelector` from the matched live node (not ephemeral distilled id), keep `staticText` only for static control labels, and parameterize args that appear in the user request as named `slotName` values. Recipes MUST also store `title`, `intentKey`, target `packageName`, `appVersionCode`, and `slots`.

#### Scenario: set_text matching the user query becomes a slot
- **WHEN** a successful `set_text` value is a fragment of the user request
- **THEN** the step stores `slotName` (e.g. `text`) instead of a fixed user-specific literal only

### Requirement: Local recipe auto-replay without per-screen LLM
Before the LLM screen ReAct loop, enabled recipes MUST be matched by `intentKey` + target package (honoring `DefaultAppsStore`) with required slots filled, then executed by `ActionRecipeReplayer` without sending the tree to the LLM, using `ScreenSnapshotWaiter`, `NodeRematchPolicy`, overlay/TTS/pause/Plan, and `ActionMemory:*` logs.

#### Scenario: Matching enabled recipe replays locally
- **WHEN** the user repeats a request that matches an enabled recipe with all slots filled
- **THEN** steps run locally without LLM screen analysis and use overlay/TTS/Plan for each step

### Requirement: Safe LLM fallback and recipe self-heal
On rematch miss, unexpected package/dialog, or version mismatch the system MUST stop without blind clicks, increment `failCount`, disable at `failCount >= 3`, and continue via LLM with completed-step context. A successful LLM fallback MUST self-heal selectors/`appVersionCode` and reset `failCount = 0`.

#### Scenario: Rematch miss falls back to LLM
- **WHEN** a replay step cannot find its target after screen stabilization
- **THEN** replay stops without a blind click, `failCount` increases, and the orchestrator continues with completed-step context

#### Scenario: Successful fallback heals the recipe
- **WHEN** LLM fallback completes the task successfully after a replay miss
- **THEN** the recipe is updated with new selectors and `appVersionCode`, and `failCount` is reset to 0

#### Scenario: Three consecutive failures disable auto-run
- **WHEN** `failCount` reaches 3 without a successful heal
- **THEN** the recipe is set to `enabled = false` until re-learned or manually re-enabled
