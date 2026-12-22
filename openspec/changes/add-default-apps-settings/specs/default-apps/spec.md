## ADDED Requirements

### Requirement: Vox default app categories
The system SHALL persist a per-category default app selection for Vox (independent of Android system defaults) for: messenger, mail, calls and contacts, calendar, task manager, notes, maps and navigation, and time/clocks (alarm, timer, stopwatch). Each category SHALL allow either a concrete installed app (`packageName` + `appLabel`) or an unset selection meaning «ask every time / system default».

#### Scenario: Persist messenger default
- **WHEN** the user selects Telegram as the Vox messenger default
- **THEN** `DefaultAppsStore` exposes that selection via `StateFlow` and survives process restart

#### Scenario: Clear selection
- **WHEN** the user chooses «Не выбрано (спрашивать)» for a category
- **THEN** that category has no packaged default and the agent falls back to current clarify-on-ambiguity behavior

#### Scenario: Uninstalled app
- **WHEN** a stored package is no longer installed
- **THEN** the effective selection for that category is treated as unset (and MAY be cleared from storage)

### Requirement: Installed apps catalog
The system SHALL list all launchable installed apps (MAIN/LAUNCHER), sorted by label, and SHALL rank known suitable packages for each category into a «Подходящие» section ahead of the full list. Search SHALL filter by app label (and package name). Package visibility for Android 11+ SHALL be declared via `<queries>` (launcher + relevant intents such as `mailto:`, `tel:`, `ACTION_SEND`, calendar, `SET_ALARM` / `SET_TIMER`).

#### Scenario: Recommended messengers
- **WHEN** Telegram and WhatsApp are installed
- **THEN** both appear in the messenger «Подходящие» list before unrelated apps

#### Scenario: Recommended clocks
- **WHEN** Google Clock or Xiaomi DeskClock is installed
- **THEN** it appears in the time/clocks «Подходящие» list (known packages and `SET_ALARM` / `SET_TIMER` handlers)

#### Scenario: Arbitrary app selectable
- **WHEN** the user searches the full installed list
- **THEN** any launchable app can be chosen as the Vox default for that category
