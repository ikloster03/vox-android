## ADDED Requirements

### Requirement: Self-Check nested Settings destination
The Settings hub SHALL include a navigation row for Self-Check («Режим проверки» / «Self-Check») as a nested settings destination (route `self_check`), listed next to App Explorer. Activating the row SHALL open the Self-Check screen; Back SHALL return to the Settings hub. The floating bottom pill SHALL be hidden on this nested route.

#### Scenario: Hub lists Self-Check beside App Explorer
- **WHEN** the user opens the Settings hub
- **THEN** they see a Self-Check row with title and short subtitle, and tapping it navigates to `self_check`

#### Scenario: Nested Self-Check hides pill
- **WHEN** the user is on the Self-Check screen
- **THEN** `isNestedSettingsRoute` is true and the floating bottom pill is hidden
