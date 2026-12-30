## ADDED Requirements

### Requirement: Settings Language destination
The Settings hub SHALL include a Language nested destination. Floating bottom bar SHALL hide on the Language route. `VoxNavigation.titleResFor` SHALL resolve a title for Language. Release E2E smoke SHALL assert Language is among `settingsHubDestinations`.

#### Scenario: Language is a hub destination
- **WHEN** navigation policy is inspected
- **THEN** `language` is in `settingsHubDestinations`, hides the bottom pill, and has a non-null title resource

#### Scenario: Release E2E hub count
- **WHEN** Release E2E smoke asserts Settings hub destinations
- **THEN** the list includes Language and matches `VoxNavigation.settingsHubDestinations`
