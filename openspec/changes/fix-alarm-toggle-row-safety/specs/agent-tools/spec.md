## ADDED Requirements

### Requirement: Never Toggle Non-Matching Rows Or Unverified Destructive Sheets
RU/EN system prompts SHALL forbid toggling any list row whose `"row"` is not the user-requested target, and SHALL require verifying destructive sheets («Отключен насовсем» / permanent-disable) or else Back/Cancel + `read_screen`.

#### Scenario: Prompt forbids wrong-row toggles
- **WHEN** the default RU or EN system prompt is built
- **THEN** it states that non-matching `"row"` must not be toggled

#### Scenario: Prompt mentions permanent-disable sheet caution
- **WHEN** the default RU or EN system prompt is built
- **THEN** it mentions verifying permanent-disable confirmations against the requested item
