## MODIFIED Requirements

### Requirement: Two-tab root bottom navigation
The app SHALL expose exactly two root bottom-navigation destinations: **Assistant** («Ассистент», route `chat`) and **Settings** («Настройки»). Plan and Memory MUST NOT appear as root tabs. The tab list MUST remain structured so additional root destinations (e.g. Tasks, Notes) can be appended later without renaming Assistant or Settings.

#### Scenario: Root tabs are Chat and Settings only
- **WHEN** the user is on a root destination (Assistant/Chat or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly two tabs labeled «Ассистент» / «Assistant» (route `chat`) and «Настройки» / «Settings»

### Requirement: Nested Plan and Memory destinations
Plan and Memory (plus Plan completed, Plan task editor, Memory fact/action editors) SHALL be nested under Assistant — not root tabs. The floating pill MUST stay hidden on all of them. Back from Plan/Memory returns to Assistant/Chat; editor Back pops to the parent Plan/Memory (or Completed).

#### Scenario: Nested plan routes hide the pill
- **WHEN** the user is on Plan, Plan completed, or a Plan task editor
- **THEN** the floating pill is hidden whether or not the IME is visible

#### Scenario: Nested memory routes hide the pill
- **WHEN** the user is on Memory or a Memory fact/action editor
- **THEN** the floating pill is hidden whether or not the IME is visible

#### Scenario: Root tabs unchanged
- **WHEN** the app starts on the main graph
- **THEN** root tabs remain exactly Assistant (`chat`) and Settings

### Requirement: Permissions holds former setup controls
The former Setup / permissions content (default assistant, accessibility, microphone, contacts, phone, HyperOS/battery hints, and related actions) SHALL live entirely on the Permissions screen with no loss of controls. The app version line MUST NOT appear on Permissions.

#### Scenario: Permissions keeps former setup controls
- **WHEN** the user opens Permissions from Settings
- **THEN** all former Setup permission/status rows and actions are available and the app version footer is not shown on that screen

## ADDED Requirements

### Requirement: Settings hub shows app version footer
The Settings hub SHALL show the app version at the very bottom of the scrollable content in the existing format `Vox v{versionName} ({versionCode})`, using `MaterialTheme.colorScheme` only, with a TalkBack-friendly `contentDescription`, and with bottom clearance so the line is not obscured by the floating pill.

#### Scenario: Version visible at bottom of Settings
- **WHEN** the user opens the Settings hub and scrolls to the end
- **THEN** they see the version line and TalkBack can announce the app version

#### Scenario: Version cleared of the floating pill
- **WHEN** the Settings hub is shown with the IME closed
- **THEN** the version line sits above the floating pill via existing bottom content padding / clearance

### Requirement: Assistant overflow opens Plan and Memory
Opening «Память» / «Memory» or «Планирование» / «Plan» from the Assistant overflow menu SHALL navigate to the existing Memory or Plan screens as nested destinations (pill hidden, Back to Assistant).

#### Scenario: Overflow Memory navigation
- **WHEN** the user chooses Memory from the Assistant overflow menu
- **THEN** the Memory screen opens with Back returning to Assistant/Chat

#### Scenario: Overflow Plan navigation
- **WHEN** the user chooses Plan from the Assistant overflow menu
- **THEN** the Plan screen opens with Back returning to Assistant/Chat and completed-tasks navigation from Plan still works

### Requirement: Back from Plan or Memory to Assistant
System Back and toolbar Back on the Plan or Memory root screens SHALL return to the Assistant Chat screen.

#### Scenario: Toolbar Back from Plan
- **WHEN** the user activates TopAppBar Back on Plan
- **THEN** navigation returns to Assistant/Chat

#### Scenario: Toolbar Back from Memory
- **WHEN** the user activates TopAppBar Back on Memory
- **THEN** navigation returns to Assistant/Chat
