## ADDED Requirements

### Requirement: On-device LLM settings destination
The Settings hub SHALL include a nested destination for on-device LLM management (`on_device_llm`) in addition to existing destinations (permissions, system APIs, AppFunctions, MCP, default apps, language, models, cloud LLM, test).

#### Scenario: Hub lists on-device LLM
- **WHEN** the user opens Settings
- **THEN** a row «On-device LLM» / «Локальная LLM» navigates to the on-device LLM screen and the floating bottom bar is hidden on that nested route

#### Scenario: Destination count
- **WHEN** navigation tests assert `settingsHubDestinations`
- **THEN** the list includes `on_device_llm` and the documented count matches the hub (10 destinations)
