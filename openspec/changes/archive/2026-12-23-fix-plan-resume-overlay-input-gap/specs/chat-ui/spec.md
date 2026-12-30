## MODIFIED Requirements

### Requirement: Composer clearance under message list
The chat message list MUST keep bottom content padding and an explicit gap (~12–16.dp) above the composer so the last bubble never sticks to the «Сообщение» field. When the floating bottom pill is visible (IME closed), there MUST be a clear visual gap of about 10–12.dp between the composer row and the top of the pill. Existing IME hide-pill behavior MUST remain.

#### Scenario: Last message clears the composer
- **WHEN** the chat has at least one message and the IME is closed
- **THEN** the last bubble sits above the composer with a visible gap and does not overlap the floating pill

#### Scenario: Composer clears the floating pill
- **WHEN** the Chat tab is shown and the soft keyboard is closed
- **THEN** the «Сообщение» composer and mic button sit above the floating bottom menu with about 10–12.dp of empty space between them

#### Scenario: Focusing the message field lifts the composer
- **WHEN** the user focuses the Chat message field and the IME opens
- **THEN** the floating pill is hidden and the composer remains fully visible above the keyboard
