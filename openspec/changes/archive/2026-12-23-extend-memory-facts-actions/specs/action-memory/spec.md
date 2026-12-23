## ADDED Requirements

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
