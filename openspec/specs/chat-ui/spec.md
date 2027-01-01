# chat-ui Specification

## Purpose

Telegram-style chat bubbles, composer, Memory surfaces, and related chat chrome on the Vox palette.

## Requirements

### Requirement: Floating capsule chat header
The Chat (Assistant) screen SHALL show a floating rounded capsule header using only `MaterialTheme.colorScheme` tokens. The header MUST show the assistant name and a live status from agent/STT state. The top-right corner MUST expose a three-dots overflow menu (`MoreVert`) with a clear TalkBack `contentDescription` («Меню ассистента» / «Assistant menu»). Invented call controls MUST NOT appear.

#### Scenario: Header shows status while agent is busy
- **WHEN** the agent is processing a turn
- **THEN** the capsule header status reflects the busy/status line and TalkBack can focus the header as one region

#### Scenario: Overflow menu control is announced
- **WHEN** TalkBack focuses the three-dots control
- **THEN** it is announced as the Assistant menu button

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
Clearing chat history MUST be available from the Assistant overflow menu as «Очистить чат» / «Clear chat» and MUST require an explicit confirmation dialog before deletion. A dedicated clear-chat icon button MUST NOT remain in the Chat header. Memory management MUST NOT use a dropdown overlay for fact CRUD on the Chat screen (Memory opens as a nested destination).

#### Scenario: Clear chat requires confirmation
- **WHEN** the user activates Clear chat from the Assistant overflow menu
- **THEN** a confirmation dialog appears before history is deleted

#### Scenario: Header has no duplicate clear icon
- **WHEN** the Chat header is shown
- **THEN** only the overflow menu control appears on the trailing side (no DeleteSweep clear button)

### Requirement: Dedicated Memory screen
The Memory root SHALL list saved facts as compact ≤2-line rows with trailing delete (≥48.dp, TalkBack, confirm). Add MUST be a bottom-end FAB that opens `VoxQuickAddSheet` for create. Tapping a fact MUST open a full-screen editor. Empty state MUST stay clear; layout MUST clear the floating pill; colors MUST use `MaterialTheme.colorScheme` only.

#### Scenario: Empty memory is understandable
- **WHEN** there are no saved facts
- **THEN** the Memory screen shows an empty-state message and still offers add via FAB

#### Scenario: Delete fact confirms
- **WHEN** the user chooses to delete a fact from the list icon or editor
- **THEN** a confirmation dialog is required before the fact is removed

#### Scenario: Tap opens memory editor
- **WHEN** the user taps a memory fact row
- **THEN** a dedicated editor screen opens (not a dialog) with the fact text editable

#### Scenario: FAB opens Quick-Add create
- **WHEN** the user activates the Memory Facts add FAB
- **THEN** `VoxQuickAddSheet` opens and a successful submit creates a fact without navigating to the full-screen create editor

### Requirement: Memory fact editor page
Editing a memory fact SHALL use a full-screen page with Back, text field, category, Save, and Delete-with-confirmation. Creating from the FAB MUST use `VoxQuickAddSheet`. The store MUST support updating an existing fact by id. Back MUST return to the Memory root.

#### Scenario: Edit persists fact text
- **WHEN** the user changes a fact on the editor page and saves
- **THEN** the Memory list shows the updated text for the same fact id

#### Scenario: Quick-Add create persists fact
- **WHEN** the user submits a non-blank fact in Quick-Add with an optional category
- **THEN** `ChatMemoryStore` stores the fact and the Facts list shows it

### Requirement: Memory Facts and Actions subsections
The Memory root SHALL show «Факты» | «Действия» segmented control on `MaterialTheme.colorScheme`, ≥48.dp, TalkBack `Role.Tab` + `selected`. Facts rows ≤2 lines with delete-with-confirmation and FAB add via Quick-Add. Actions rows ≤2 lines with delete-with-confirmation, no add FAB. Nested editors MUST hide the floating pill.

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

### Requirement: Assistant overflow menu items
The Assistant overflow menu SHALL list, in order: (1) Clear chat, (2) Memory, (3) Plan («Планирование» / «Plan»), each with TalkBack-friendly labels matching RU/EN strings.

#### Scenario: Menu lists three actions
- **WHEN** the user opens the Assistant overflow menu
- **THEN** they see Clear chat, Memory, and Plan in that order
