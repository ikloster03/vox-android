## ADDED Requirements

### Requirement: Two-tab root bottom navigation
The app SHALL expose exactly two root bottom-navigation destinations: **Chat** («Чат») and **Settings** («Настройки»).

#### Scenario: Root tabs are Chat and Settings only
- **WHEN** the user is on a root destination (Chat or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly two tabs labeled «Чат» and «Настройки»

### Requirement: Telegram-style floating pill chrome
The bottom bar SHALL render as a floating pill above the system navigation insets, with soft shadow and a thin translucent border. The selected tab SHALL use a subtle oval surface tint and a Telegram-blue accent for icon and label; the unselected tab SHALL use a transparent background with clear contrasting icon and label. Screen content on root tabs MUST NOT be obscured by the pill.

#### Scenario: Selected tab accent
- **WHEN** the Chat tab is selected
- **THEN** Chat shows the selected surface tint and accent color, and Settings appears unselected (and vice versa when Settings is selected)

#### Scenario: Content clears the pill
- **WHEN** the user scrolls or views content on Chat or Settings
- **THEN** interactive content remains reachable above the floating pill via bottom content padding

### Requirement: Bottom tab TalkBack semantics
Each bottom tab MUST expose TalkBack-friendly semantics: `Role.Tab`, `selected`, a textual label / `contentDescription`, and a minimum touch target of 48dp.

#### Scenario: TalkBack announces tabs
- **WHEN** TalkBack focuses a bottom tab
- **THEN** the control is announced as a tab with its label and selected state

### Requirement: Settings hub with four nested destinations
The Settings root screen SHALL be a hub listing four navigation rows — **Permissions** («Разрешения»), **Models** («Модели»), **LLM**, **Test** («Тест») — each with an icon, title, short subtitle hint, and a trailing chevron. Activating a row SHALL navigate to the corresponding nested screen.

#### Scenario: Hub lists four entries
- **WHEN** the user opens Settings
- **THEN** they see navigation rows for Permissions, Models, LLM, and Test

### Requirement: Permissions holds former setup controls
The former Setup / permissions content (default assistant, accessibility, microphone, contacts, phone, HyperOS/battery hints, version line, and related actions) SHALL live entirely on the Permissions screen with no loss of controls.

#### Scenario: Permissions keeps former setup controls
- **WHEN** the user opens Permissions from Settings
- **THEN** all former Setup permission/status rows and actions are available on that screen

### Requirement: Nested screens hide the pill and support Back
On nested Settings destinations (Permissions, Models, LLM, Test) the floating bottom pill SHALL be hidden. Each nested screen SHALL show a top app bar with the screen title and a Back action that returns to the Settings hub. The system Back gesture/button SHALL likewise return to the Settings hub.

#### Scenario: Pill hidden on nested screen
- **WHEN** the user navigates from Settings to Permissions (or Models / LLM / Test)
- **THEN** the floating bottom pill is not shown and a TopAppBar with Back is visible

#### Scenario: Back returns to Settings hub
- **WHEN** the user activates TopAppBar Back or system Back on a nested Settings screen
- **THEN** navigation returns to the Settings hub
