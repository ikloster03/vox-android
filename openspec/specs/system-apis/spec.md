# system-apis Specification

## Purpose

Native System API tools and Settings status for contacts, SMS, calendar, media, and related permissions.

## Requirements

### Requirement: System API Preferences And Status
The system SHALL persist a per-API enable toggle (default on) for Contacts, Calls, SMS, Calendar, Media & volume, Clocks, Accessibility, and AppFunctions, and SHALL expose a real runtime status of Working, No permission, Disabled, or Unavailable.

#### Scenario: Disabled API reports Disabled
- **WHEN** the user turns off the Contacts API toggle
- **THEN** Contacts status is Disabled even if `READ_CONTACTS` is granted

#### Scenario: Missing permission reports No permission
- **WHEN** Contacts API is enabled but `READ_CONTACTS` is not granted
- **THEN** Contacts status is No permission

### Requirement: Native System API Tools Without UI
The agent SHALL expose native tools `search_contacts`, `create_contact`, `call_phone`, `get_call_log`, `read_sms`, `send_sms`, `list_calendar_events`, `create_calendar_event`, `delete_calendar_event`, `media_control`, and `set_volume` that use Android ContentProviders / managers without requiring Accessibility UI clicks when the matching API is enabled and permitted.

#### Scenario: search_contacts with permission
- **WHEN** Contacts API is enabled, `READ_CONTACTS` is granted, and the LLM calls `search_contacts`
- **THEN** the tool returns matching name/phone/email rows without opening a contacts UI

#### Scenario: Tool blocked when API off or no permission
- **WHEN** the matching API is disabled or a required permission is missing
- **THEN** the tool returns a localized error pointing the user to Settings → System APIs

### Requirement: Destructive Calendar Delete Requires Confirmation
`delete_calendar_event` SHALL be a sensitive tool and SHALL execute only after explicit user confirmation.

#### Scenario: delete_calendar_event awaits confirmation
- **WHEN** the LLM calls `delete_calendar_event`
- **THEN** `awaitingConfirmation` is true until the user confirms

### Requirement: System APIs Settings Page
Settings SHALL include a System APIs destination listing all APIs with status, enable toggle, TalkBack-friendly ≥48.dp rows, and tap-to-request permission or open system settings when status is No permission.

#### Scenario: Hub opens System APIs
- **WHEN** the user opens Settings → System APIs
- **THEN** the nested screen lists Contacts, Calls, SMS, Calendar, Media & volume, Clocks, Accessibility, and AppFunctions

### Requirement: AppFunctions Discovery And Status
The app SHALL discover `AppFunctionService` packages and SHALL report AppFunctions status as Unavailable, No permission, or Working. `AppFunctionManager` SHALL be accessed only via reflection on API 36+. The app SHALL remain usable without `EXECUTE_APP_FUNCTIONS`.

#### Scenario: Pre-Android 16 reports Unavailable
- **WHEN** the device SDK is below 36
- **THEN** AppFunctions status is Unavailable and discovered AppFunctionService packages are still listed

#### Scenario: Missing EXECUTE_APP_FUNCTIONS still lists apps
- **WHEN** the manager is available but `EXECUTE_APP_FUNCTIONS` is not granted
- **THEN** status is No permission and the discovered app list is still shown

### Requirement: AppFunctions Settings Page
Settings SHALL include a dedicated AppFunctions page with support status, Refresh, a compact discovered-app list, tap details, and a localized EN/RU empty state. The page SHALL open from the Settings hub and from the AppFunctions row on System APIs.

#### Scenario: Hub opens AppFunctions
- **WHEN** the user opens Settings → AppFunctions or taps the AppFunctions row on System APIs
- **THEN** the dedicated page shows support status, Refresh, and the discovered app list or the empty state

### Requirement: AppFunctions Agent Tools
The agent SHALL expose `list_app_functions` and `execute_app_function(package_name, function_id, parameters_json?)`. Execution errors including SecurityException SHALL be honest localized failures that tell the agent to fall back to MCP or UI.

#### Scenario: list_app_functions returns discovered packages
- **WHEN** the LLM calls `list_app_functions`
- **THEN** the tool returns AppFunctions status and discovered packages/functions without claiming success for a missing execute

#### Scenario: execute without permission is honest
- **WHEN** `execute_app_function` fails because permission or AppFunctionManager is missing
- **THEN** the tool returns an error suggesting MCP or UI and does not claim the function ran
