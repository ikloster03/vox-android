## ADDED Requirements

### Requirement: Agent prompt and copy follow effective locale
The agent system prompt, default-apps prompt block, and user-facing fallback / confirmation guidance messages SHALL be localized for the effective app language (`EN` or `RU`). When effective language is English, the agent SHALL be instructed to reply in English; when Russian, in Russian.

#### Scenario: English default-apps block
- **WHEN** effective language is `EN` and at least one default app is set
- **THEN** `DefaultAppsPromptFormatter` emits an English header and English category labels

#### Scenario: Russian default-apps block
- **WHEN** effective language is `RU` and at least one default app is set
- **THEN** the block uses the Russian header and Russian category labels

#### Scenario: Stored category ids stay stable
- **WHEN** the UI language changes
- **THEN** persisted `DefaultAppCategory.id` values and other JSON identifiers are unchanged
