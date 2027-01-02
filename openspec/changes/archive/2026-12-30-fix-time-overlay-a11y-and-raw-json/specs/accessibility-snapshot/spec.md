## ADDED Requirements

### Requirement: Explicit error when Accessibility service is disconnected
When Android Settings list Vox Accessibility as enabled but `VoxAccessibilityService` is not bound (`instance == null`), `read_screen`, `wait_for`, and `ui_action` MUST return a clear, actionable error telling the agent/user that the Accessibility service disconnected (e.g. after a crash or system restart) and needs to be toggled off/on in Accessibility settings. They MUST NOT silently return an empty screen `[]` in that disconnected state.

#### Scenario: read_screen while service unbound
- **WHEN** Settings still show Accessibility enabled but the service instance is null
- **THEN** `read_screen` returns an error (not `Ok("[]")`) that mentions disconnection / rebound

#### Scenario: wait_for while service unbound
- **WHEN** `wait_for` runs with no live service instance
- **THEN** the tool returns an actionable A11y-disconnected error

#### Scenario: open_url without live A11y still opens the browser
- **WHEN** `open_url` runs successfully but Accessibility is not bound
- **THEN** the browser/URL still opens and the tool result’s human message states that the page was opened but the screen could not be read because Accessibility is inactive
