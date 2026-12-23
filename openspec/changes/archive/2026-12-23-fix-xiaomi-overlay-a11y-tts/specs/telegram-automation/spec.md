## ADDED Requirements

### Requirement: Read App Window Under Overlay
Telegram UI discovery (`liveNodes` / chat list / composer) SHALL use the same non-Vox preferred application window as semantic clicks, not raw `rootInActiveWindow` when that root is the Vox overlay. After opening a chat via list tap or gesture, the system SHALL wait for screen settle before looking for the message field.

#### Scenario: Saved Messages under overlay
- **WHEN** `send_telegram_message` runs while the assistant overlay package would be the active window
- **THEN** chat/search/composer lookup uses a non-`ru.vox.assistant` application window root when available

#### Scenario: Settle after chat tap
- **WHEN** a chat row tap succeeds from the visible list
- **THEN** the adapter delays before resolving the message composer field
