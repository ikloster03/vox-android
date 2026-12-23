## ADDED Requirements

### Requirement: System APIs And MCP Settings Destinations
The Settings hub SHALL include nested destinations `system_apis`, `app_functions`, and `mcp_servers`, plus detail route `mcp_server_edit/{serverId}`. The floating bottom bar SHALL hide on these routes. `VoxNavigation.titleResFor` SHALL resolve titles for them. Release E2E smoke SHALL assert the hub destinations.

#### Scenario: Hub lists System APIs, AppFunctions, and MCP
- **WHEN** `settingsHubDestinations` is inspected
- **THEN** it includes `system_apis`, `app_functions`, and `mcp_servers` and hides the bottom pill on those routes and on `mcp_server_edit/*`
