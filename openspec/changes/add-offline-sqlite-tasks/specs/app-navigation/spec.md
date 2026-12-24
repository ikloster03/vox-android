## REMOVED Requirements

### Requirement: Two-tab root bottom navigation
**Reason:** Replaced by three root tabs (Assistant · Tasks · Settings) while Plan/Memory stay nested.
**Migration:** Update `rootTabs` / `VoxBottomTabs` and nav/E2E contracts to three tabs.

#### Scenario: Root tabs are Chat and Settings only
- **WHEN** the user is on a root destination (Chat or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly two tabs labeled «Чат» and «Настройки»

## ADDED Requirements

### Requirement: Three-tab root bottom navigation with Tasks
The app SHALL expose exactly three root bottom-navigation destinations: **Assistant** («Ассистент», route `chat`), **Tasks** («Задачи», route `tasks`), and **Settings** («Настройки»). Plan and Memory remain nested under Assistant. A future Notes root tab MAY insert after Tasks without renaming these routes.

#### Scenario: Root tabs are Assistant, Tasks, and Settings
- **WHEN** the user is on a root destination (Assistant, Tasks, or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly three tabs labeled «Ассистент», «Задачи», and «Настройки» (EN: Assistant, Tasks, Settings)

#### Scenario: Tasks editor hides the pill
- **WHEN** the user opens a task editor from the Tasks tab
- **THEN** the floating bottom pill is hidden and Back returns to the Tasks list
