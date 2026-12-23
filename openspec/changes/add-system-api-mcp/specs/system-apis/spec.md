## ADDED Requirements

### Requirement: System API Preferences And Status
The system SHALL persist a per-API enable toggle (default on) for Contacts, Calls, SMS, Calendar, Media & volume, Clocks, and Accessibility, and SHALL expose a real runtime status of Working, No permission, Disabled, or Unavailable.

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
- **THEN** the nested screen lists Contacts, Calls, SMS, Calendar, Media & volume, Clocks, and Accessibility
