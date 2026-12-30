# chat-ui Specification

## Purpose

Telegram-style chat bubbles, composer, Memory surfaces, and related chat chrome on the Vox palette.

## Requirements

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

### Requirement: Readable chat bubble spacing
Consecutive same-`role` turns SHALL keep an in-group vertical gap of about 8.dp. Sender switches SHALL use a larger gap of about 14.dp. Bubbles MUST NOT visually merge into a continuous wall.

#### Scenario: Same-sender messages stay separable
- **WHEN** two consecutive user messages share the same calendar day
- **THEN** the gap between their bubbles is about 8.dp and both remain visually distinct

#### Scenario: Sender switch uses larger gap
- **WHEN** a user message is followed by an assistant message
- **THEN** the vertical gap between those bubbles is about 14.dp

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
### Requirement: Chat header clear-chat confirmation
The Chat header MAY expose clear-chat, but clearing history MUST require an explicit confirmation dialog. Memory management MUST NOT use a dropdown overlay on the Chat screen.

#### Scenario: Clear chat requires confirmation
- **WHEN** the user activates clear-chat from the Chat header
- **THEN** a confirmation dialog appears before history is deleted

### Requirement: Dedicated Memory screen
The Memory root screen SHALL list saved facts as compact ≤2-line rows with a trailing delete `IconButton` (≥48.dp, TalkBack including the fact) that requires confirmation. Add MUST be a bottom-end FAB opening a full-screen create page. Tapping a fact MUST open a full-screen editor with Back, Save, and Delete-with-confirmation. Empty state MUST stay clear; layout MUST clear the floating pill; colors MUST use `MaterialTheme.colorScheme` only.

#### Scenario: Empty memory is understandable
- **WHEN** there are no saved facts
- **THEN** the Memory screen shows an empty-state message and still offers add via FAB

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact from the list icon or editor
- **THEN** a confirmation dialog is required before the fact is removed

#### Scenario: Tap opens memory editor
- **WHEN** the user taps a memory fact row
- **THEN** a dedicated editor screen opens (not a dialog) with the fact text editable

### Requirement: Memory fact editor page
Creating or editing a memory fact SHALL use a full-screen page with Back, a text field, Save, and Delete-with-confirmation (edit mode). The store MUST support updating an existing fact by id. Back MUST return to the Memory root.

#### Scenario: Edit persists fact text
- **WHEN** the user changes a fact on the editor page and saves
- **THEN** the Memory list shows the updated text for the same fact id

### Requirement: Memory Facts and Actions subsections
The Memory root SHALL show a compact segmented control «Факты» | «Действия» using `MaterialTheme.colorScheme`, touch targets ≥48.dp, and TalkBack `Role.Tab` + `selected`. Facts rows SHALL be ≤2 lines (text; category · source) with delete-with-confirmation and FAB add. Actions rows SHALL be ≤2 lines (title; app · steps · enabled) with delete-with-confirmation, no add FAB, and a clear empty state. Nested fact/recipe editors MUST hide the floating pill.

#### Scenario: Empty memory facts is understandable
- **WHEN** there are no saved facts and the Facts tab is selected
- **THEN** the Memory screen shows an empty-state message and still offers add via FAB

#### Scenario: Empty actions is understandable without FAB
- **WHEN** there are no action recipes and the Actions tab is selected
- **THEN** the Memory screen shows an empty-state message and does not show an add FAB

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact from the list icon or editor
- **THEN** a confirmation dialog is required before the fact is removed

#### Scenario: Tap opens memory editor
- **WHEN** the user taps a memory fact row
- **THEN** a dedicated editor screen opens with editable text and category

#### Scenario: Segmented control is accessible
- **WHEN** TalkBack focuses the Facts or Actions segment
- **THEN** the control exposes `Role.Tab`, a clear label, and `selected` matching the active subsection

### Requirement: Action recipe detail page
Tapping an action recipe SHALL open a full-screen detail page (pill hidden) with rename, an «Авто-прогон» switch bound to `enabled`, a human-readable step list, and delete-with-confirmation. The switch MUST persist via `ActionMemoryStore.setEnabled`; auto-run execution is out of scope.

#### Scenario: Toggle auto-run persists
- **WHEN** the user toggles «Авто-прогон» on a recipe detail page
- **THEN** `ActionMemoryStore` persists the new `enabled` value and the Actions list subtitle reflects it

### Requirement: Action recipe stats and slots in Memory UI
«Память → Действия» list and detail SHALL show auto-run status (`Включено` / `Отключено` / `Отключено (ошибки)`), `successCount`/`failCount`, app version when known, slots, and human-readable steps with Vox compact styling and TalkBack targets ≥ `48.dp`.

#### Scenario: Detail shows stats and disabled-by-errors status
- **WHEN** the user opens a recipe auto-disabled after repeated replay failures
- **THEN** detail shows failure stats and «Отключено (ошибки)» while allowing manual re-enable
