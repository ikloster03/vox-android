## ADDED Requirements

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
