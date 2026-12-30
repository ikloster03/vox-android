## REMOVED Requirements

### Requirement: Three-tab root bottom navigation with Tasks
**Reason:** Replaced by four root tabs (Assistant · Tasks · Notes · Settings) while Plan/Memory stay nested.
**Migration:** Update `rootTabs` / `VoxBottomTabs` and nav/E2E contracts to four tabs.

#### Scenario: Root tabs are Assistant, Tasks, and Settings
- **WHEN** the user is on a root destination (Assistant, Tasks, or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly three tabs labeled «Ассистент», «Задачи», and «Настройки» (EN: Assistant, Tasks, Settings)

## ADDED Requirements

### Requirement: Four-tab root bottom navigation with Notes
The app SHALL expose exactly four root bottom-navigation destinations: **Assistant** («Ассистент», route `chat`), **Tasks** («Задачи», route `tasks`), **Notes** («Заметки», route `notes`), and **Settings** («Настройки»). Plan and Memory remain nested under Assistant.

#### Scenario: Root tabs are Assistant, Tasks, Notes, and Settings
- **WHEN** the user is on a root destination (Assistant, Tasks, Notes, or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly four tabs labeled «Ассистент», «Задачи», «Заметки», and «Настройки» (EN: Assistant, Tasks, Notes, Settings)

#### Scenario: Notes editor hides the pill
- **WHEN** the user opens a note editor from the Notes tab
- **THEN** the floating bottom pill is hidden and Back returns to the Notes list
