# telegram-automation

Telegram messaging / VoIP and accessibility click reliability used by Telegram UI automation.

## Requirements

### Requirement: Distinguish Message And Call Tools
The system SHALL route text messages to `send_telegram_message` and Telegram VoIP calls to `call_telegram`, never substituting one for the other.

#### Scenario: «позвони … через телеграм» uses call_telegram
- **WHEN** the user asks to call someone via Telegram
- **THEN** the agent uses `call_telegram` (not `send_telegram_message`)

### Requirement: Semantic Click Fallbacks
`ui_action` click / Telegram list taps SHALL try `ACTION_CLICK`, then clickable parents (skipping overly broad list/scroll containers), then a short `dispatchGesture` center tap when bounds are valid.

#### Scenario: Parent walk stops at RecyclerView
- **WHEN** walking parents after a failed click
- **THEN** traversal stops at broad targets such as `RecyclerView` / `ListView` / `ScrollView`

#### Scenario: Valid bounds enable gesture tap
- **WHEN** `ACTION_CLICK` and parent clicks fail but on-screen bounds have positive area
- **THEN** a gesture tap at the bounds center is eligible (`canPerformGestures` enabled in a11y config)

### Requirement: Chat And Text Arguments
For `send_telegram_message`, `chat` SHALL be the contact/chat search target and `text` SHALL be the message body; confirmation copy SHALL be human-readable without raw JSON.

### Requirement: Read App Window Under Overlay
Telegram UI discovery (`liveNodes` / chat list / composer) SHALL use the same non-Vox preferred application window as semantic clicks, not raw `rootInActiveWindow` when that root is the Vox overlay. After opening a chat via list tap or gesture, the system SHALL wait for screen settle before looking for the message field.

#### Scenario: Saved Messages under overlay
- **WHEN** `send_telegram_message` runs while the assistant overlay package would be the active window
- **THEN** chat/search/composer lookup uses a non-`ru.vox.assistant` application window root when available

#### Scenario: Settle after chat tap
- **WHEN** a chat row tap succeeds from the visible list
- **THEN** the adapter delays before resolving the message composer field
