## ADDED Requirements

### Requirement: Readable chat bubble spacing
Consecutive same-`role` turns SHALL keep an in-group vertical gap of about 8.dp. Sender switches SHALL use a larger gap of about 14.dp. Bubbles MUST NOT visually merge into a continuous wall.

#### Scenario: Same-sender messages stay separable
- **WHEN** two consecutive user messages share the same calendar day
- **THEN** the gap between their bubbles is about 8.dp and both remain visually distinct

#### Scenario: Sender switch uses larger gap
- **WHEN** a user message is followed by an assistant message
- **THEN** the vertical gap between those bubbles is about 14.dp

### Requirement: Composer clearance under message list
The chat message list MUST keep bottom content padding and an explicit gap (~12–16.dp) above the composer so the last bubble never sticks to the «Сообщение» field or the floating bottom pill, with or without the IME open. Existing IME hide-pill behavior MUST remain.

#### Scenario: Last message clears the composer
- **WHEN** the chat has at least one message and the IME is closed
- **THEN** the last bubble sits above the composer with a visible gap and does not overlap the floating pill

#### Scenario: Focusing the message field lifts the composer
- **WHEN** the user focuses the Chat message field and the IME opens
- **THEN** the floating pill is hidden and the composer remains fully visible above the keyboard

### Requirement: Chat header clear-chat confirmation
The Chat header MAY expose clear-chat, but clearing history MUST require an explicit confirmation dialog. Memory management MUST NOT use a dropdown overlay on the Chat screen.

#### Scenario: Clear chat requires confirmation
- **WHEN** the user activates clear-chat from the Chat header
- **THEN** a confirmation dialog appears before history is deleted

### Requirement: Dedicated Memory screen
The app SHALL provide a full Memory screen with an add-fact form, a readable list of saved facts, delete-with-confirmation, empty state, and bottom clearance above the floating pill. TalkBack descriptions MUST include the fact text and destructive intent.

#### Scenario: Empty memory is understandable
- **WHEN** there are no saved facts
- **THEN** the Memory screen shows an empty-state message and still offers add-fact

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact
- **THEN** a confirmation dialog is required before the fact is removed
