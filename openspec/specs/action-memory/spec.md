# action-memory Specification

## Purpose

Local ActionMemory recipes: durable UI selectors, record/replay, and safe self-heal fallbacks.

## Requirements

### Requirement: Action recipe persistence store
The app SHALL provide `ActionMemoryStore` at `filesDir/action_memory.json` with kotlinx.serialization models `ActionRecipe`, `ActionRecipeStep`, and `ActionNodeSelector`. The store MUST expose `StateFlow` plus thread-safe `upsert`, `deleteById`, `setEnabled`, and `rename` under `ReentrantLock`. Auto-record/auto-run are out of scope; store + management UI MUST remain usable and unit-tested.

#### Scenario: Upsert persists across reload
- **WHEN** a recipe is upserted and the store is recreated on the same file
- **THEN** the recipe is present with the same id, title, steps, and enabled flag

#### Scenario: setEnabled and rename update the same id
- **WHEN** the user renames a recipe and toggles enabled
- **THEN** reload shows the new title and enabled value for that id

#### Scenario: deleteById removes only the target
- **WHEN** `deleteById` is called for an existing recipe id
- **THEN** that recipe is removed from the StateFlow and JSON file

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

### Requirement: Time Slots Are Not Recipients
`ActionSlotParameterizer` MUST treat clock times `HH:MM` (e.g. `16:30`) as slot `{time}`. Digits, times, and short duration phrases MUST NEVER be classified as `{recipient}`. Building an intent key from `поставь будильник на 16:30` MUST NOT produce `поставь будильник на {recipient}:30`.

#### Scenario: Alarm request keeps time slot
- **WHEN** slot detection/buildIntentKey runs for user query `поставь будильник на 16:30` with a numeric/time fragment from UI args
- **THEN** the intent key contains `{time}` covering `16:30` and does not contain `{recipient}:30`

### Requirement: Row Context On Recorded List Toggle Clicks
Successful UI `click` steps on targets with `"row"`, `checkable=true`, or list-item membership MUST persist non-empty `rowContext` (literal and/or `{time}`-style slots). Ephemeral distilled ids MUST stay out of selectors.

#### Scenario: Alarm toggle click stores time rowContext
- **WHEN** a successful click targets the `16:30` alarm toggle whose `"row"` contains `16:30`
- **THEN** the saved step includes `rowContext` identifying `16:30`

### Requirement: Ambiguous List Clicks Abort Replay Before Clicking
Replay MUST abort before clicking when a checkable/multi-match control lacks a `rowContext` that uniquely matches one on-screen `"row"` for the current query, then fall back to the LLM.

#### Scenario: Legacy recipe without rowContext aborts
- **WHEN** a legacy «Включено»/«Будильник» click has multiple matches and no `rowContext`
- **THEN** replay returns fallback before any click

#### Scenario: Unique rowContext replays the intended toggle
- **WHEN** `rowContext` uniquely matches the `16:30` toggle row
- **THEN** replay clicks that node and does not touch `12:00`

### Requirement: Unsafe Heal Does Not Increment Success
After mid-replay failure, LLM recovery that used `navigate_back` or ambiguous toggles without verified `rowContext` MUST NOT heal/`successCount++` that recipe.

#### Scenario: Fallback with navigate_back skips heal
- **WHEN** replay falls back and recovery issues `navigate_back` or unsafe ambiguous clicks
- **THEN** `commitIfSuccessful` does not heal or recordSuccess for that recipe

### Requirement: Action Memory Schema Migration On Load
Loading `action_memory.json` MUST disable (or drop) recipes with `{recipient}:digits` triggers and legacy ambiguous toggle clicks lacking `rowContext`/current schema, so they cannot auto-replay.

#### Scenario: Corrupted recipient time trigger disabled
- **WHEN** the file contains `intentKey` with `{recipient}:30`
- **THEN** after load that recipe is disabled and not auto-replayed

#### Scenario: Legacy ambiguous toggle recipe disabled
- **WHEN** a click step has ambiguous toggle selectors, empty `rowContext`, and old schema
- **THEN** after load the recipe is disabled until re-learned

### Requirement: Idempotent Toggle Replay
ActionMemory SHALL record `set_toggle` steps with their desired state and row
context, and replay SHALL skip the click when the switch already has that state.
Legacy alarm toggle clicks SHALL honor the goal parsed from the current request.

#### Scenario: Replayed toggle already in desired state
- **WHEN** a recipe step disables the `16:30` alarm and that switch is already off
- **THEN** replay performs no click and the step succeeds
