## ADDED Requirements

### Requirement: Three-tab root bottom navigation
The app SHALL expose exactly three root bottom-navigation destinations: **Chat** («Чат»), **Plan** («План»), and **Settings** («Настройки»).

#### Scenario: Root tabs are Chat, Plan, and Settings
- **WHEN** the user is on a root destination (Chat, Plan, or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly three tabs labeled «Чат», «План», and «Настройки»

### Requirement: Plan tab badge and TalkBack label
When there are active or paused plan tasks, the Plan tab MAY show a compact numeric badge. TalkBack semantics MUST keep `Role.Tab`, `selected`, and a label that includes the badge count when present.

#### Scenario: Badge announced
- **WHEN** there are three paused/active plan tasks and TalkBack focuses the Plan tab
- **THEN** the announcement includes the Plan label and the count
