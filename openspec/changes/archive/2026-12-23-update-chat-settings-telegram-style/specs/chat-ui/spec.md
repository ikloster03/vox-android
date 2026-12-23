## ADDED Requirements

### Requirement: Floating capsule chat header
The Chat screen SHALL show a floating rounded capsule header using only `MaterialTheme.colorScheme` tokens. The header MUST show the assistant name and a live status from agent/STT state. Only existing Chat actions (e.g. Memory) MAY appear — no invented call/menu controls.

#### Scenario: Header shows status while agent is busy
- **WHEN** the agent is processing a turn
- **THEN** the capsule header status reflects the busy/status line and TalkBack can focus the header as one region

### Requirement: Telegram-style message bubbles on Vox palette
Outgoing user bubbles SHALL align right on a primary-accent fill with high-contrast text. Incoming assistant bubbles SHALL align left on an elevated Vox surface. Corner radius SHALL be ~18.dp with a reduced ~4–6.dp tail corner on the last bubble of a consecutive same-sender run. Width MUST stay within ~82–85%. Each bubble MUST show compact in-bubble time from `ChatTurn.timestamp`.

#### Scenario: User and assistant bubbles contrast
- **WHEN** the history contains a user turn followed by an assistant turn
- **THEN** the user bubble is right-aligned with primary fill and the assistant bubble is left-aligned with elevated surface fill, each announcing sender, text, and time to TalkBack

### Requirement: Sender grouping and date separators
Consecutive same-`role` turns SHALL use tighter vertical spacing than sender switches. When timestamps exist, centered date pills SHALL separate calendar days. Existing `ChatTurn` persistence MUST remain compatible.

#### Scenario: Same-day consecutive user messages group
- **WHEN** two consecutive user messages share the same calendar day
- **THEN** no extra date pill appears between them and vertical spacing is tighter than after an assistant reply

#### Scenario: New day inserts a date pill
- **WHEN** a turn falls on a different calendar day than the previous turn
- **THEN** a centered date separator appears before that turn

### Requirement: Capsule composer with circular mic/send
The composer SHALL use a floating rounded input capsule with placeholder «Сообщение» and multi-line input with a reasonable `maxLines`. A circular 48.dp primary button SHALL show microphone when input is blank (preserving STT start / permission / auto-send-on-final) and send when input is non-blank. Busy state MUST disable send/voice appropriately.

#### Scenario: Empty input shows microphone
- **WHEN** the message field is empty and the agent is idle
- **THEN** the circular button is the microphone control with a clear TalkBack description

#### Scenario: Non-empty input shows send
- **WHEN** the user types a non-blank message
- **THEN** the circular button becomes send, submits the trimmed text, and clears the field

### Requirement: IME and floating bottom bar coexistence
Chat MUST honor the existing IME contract: root `imePadding()`, hide the floating pill while IME is visible, clear content gap while open, and restore pill/gap when closed so the composer is never covered.

#### Scenario: Focusing the message field lifts the composer
- **WHEN** the user focuses the Chat message field and the IME opens
- **THEN** the floating pill is hidden and the composer remains fully visible above the keyboard
