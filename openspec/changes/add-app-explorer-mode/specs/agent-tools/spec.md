## ADDED Requirements

### Requirement: Inject Up-To-Date App UI Map Into Prompt
When the agent targets or observes a package that has an **up-to-date** `AppUiMap` (`currentVersionCode == appVersionCode`), the system SHALL inject that map’s compact `promptSummary` into the ReAct system prompt so the agent knows screens, tabs, and key button names. Outdated maps SHALL NOT be injected; the prompt MAY include a one-line hint that the app updated and the cached UI map was invalidated.

#### Scenario: Up-to-date map is injected
- **WHEN** the foreground or target package has a stored map whose `appVersionCode` matches the installed version
- **THEN** `buildSystemPrompt` includes that map’s `promptSummary`

#### Scenario: Outdated map is skipped
- **WHEN** the stored map’s `appVersionCode` differs from the installed version
- **THEN** the map’s `promptSummary` is omitted from the system prompt
