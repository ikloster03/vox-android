## MODIFIED Requirements

### Requirement: Floating capsule chat header
The Chat (Assistant) screen SHALL show a floating rounded capsule header using only `MaterialTheme.colorScheme` tokens. The header MUST show the assistant name and a live status from agent/STT state. The top-right corner MUST expose a three-dots overflow menu (`MoreVert`) with a clear TalkBack `contentDescription` («Меню ассистента» / «Assistant menu»). Invented call controls MUST NOT appear.

#### Scenario: Header shows status while agent is busy
- **WHEN** the agent is processing a turn
- **THEN** the capsule header status reflects the busy/status line and TalkBack can focus the header as one region

#### Scenario: Overflow menu control is announced
- **WHEN** TalkBack focuses the three-dots control
- **THEN** it is announced as the Assistant menu button

### Requirement: Chat header clear-chat confirmation
Clearing chat history MUST be available from the Assistant overflow menu as «Очистить чат» / «Clear chat» and MUST require an explicit confirmation dialog before deletion. A dedicated clear-chat icon button MUST NOT remain in the Chat header. Memory management MUST NOT use a dropdown overlay for fact CRUD on the Chat screen (Memory opens as a nested destination).

#### Scenario: Clear chat requires confirmation
- **WHEN** the user activates Clear chat from the Assistant overflow menu
- **THEN** a confirmation dialog appears before history is deleted

#### Scenario: Header has no duplicate clear icon
- **WHEN** the Chat header is shown
- **THEN** only the overflow menu control appears on the trailing side (no DeleteSweep clear button)

## ADDED Requirements

### Requirement: Assistant overflow menu items
The Assistant overflow menu SHALL list, in order: (1) Clear chat, (2) Memory, (3) Plan («Планирование» / «Plan»), each with TalkBack-friendly labels matching RU/EN strings.

#### Scenario: Menu lists three actions
- **WHEN** the user opens the Assistant overflow menu
- **THEN** they see Clear chat, Memory, and Plan in that order
