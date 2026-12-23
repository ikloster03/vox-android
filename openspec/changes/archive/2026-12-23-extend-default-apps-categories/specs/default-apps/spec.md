## ADDED Requirements

### Requirement: Default apps settings UI grouping
The default-apps settings screen SHALL present the seventeen categories in four titled sections — «Связь», «Планирование и работа», «Медиа», «Здоровье и полезное» — using the existing compact Vox settings chrome (`MaterialTheme.colorScheme`, row title+subtitle ≤ 2 lines, TalkBack touch target ≥ 48.dp).

#### Scenario: Communication section order
- **WHEN** the user opens «Приложения по умолчанию»
- **THEN** «Связь» lists Messenger, SMS, Mail, Calls and contacts

#### Scenario: Media section lists five media categories
- **WHEN** the user opens «Приложения по умолчанию»
- **THEN** «Медиа» lists local music, streaming music, local video, streaming video, and audiobooks

## MODIFIED Requirements

### Requirement: Vox default app categories
The system SHALL persist a per-category default app selection for Vox (independent of Android system defaults) for: messenger, SMS, mail, calls and contacts, calendar, task manager, notes, maps and navigation, time/clocks (alarm, timer, stopwatch), local music, streaming music, local video, streaming video, audiobooks, health and fitness, blood glucose, and weather. Each category SHALL allow either a concrete installed app (`packageName` + `appLabel`) or an unset selection meaning «ask every time / system default». Stored category ids SHALL remain backward compatible with previously saved selections.

#### Scenario: Persist messenger default
- **WHEN** the user selects Telegram as the Vox messenger default
- **THEN** `DefaultAppsStore` exposes that selection via `StateFlow` and survives process restart

#### Scenario: Persist local music default
- **WHEN** the user selects VLC as the Vox local music default
- **THEN** `DefaultAppsStore` stores category id `local_music` with that package and label

#### Scenario: Persist blood glucose default via Ottai
- **WHEN** the user selects an Ottai CGM app as the blood glucose default
- **THEN** the selection is stored under category id `blood_glucose`

#### Scenario: Clear selection
- **WHEN** the user chooses «Не выбрано (спрашивать)» for a category
- **THEN** that category has no packaged default and the agent falls back to current clarify-on-ambiguity behavior

#### Scenario: Uninstalled app
- **WHEN** a stored package is no longer installed
- **THEN** the effective selection for that category is treated as unset (and MAY be cleared from storage)

#### Scenario: Legacy ids still load
- **WHEN** storage already contains selections for the original eight category ids
- **THEN** those selections continue to load after the nine new categories are added

### Requirement: Installed apps catalog
The system SHALL list all launchable installed apps (MAIN/LAUNCHER), sorted by label, and SHALL rank known suitable packages for each category into a «Подходящие» section ahead of the full list. Ranking SHALL include known package lists, relevant intent handlers, and soft label/package keyword heuristics (especially for blood glucose / Ottai, weather, audiobooks, and health). Search SHALL filter by app label (and package name). Package visibility for Android 11+ SHALL be declared via `<queries>` (launcher + relevant intents such as `mailto:`, `sms:` / `smsto:`, `tel:`, `ACTION_SEND`, calendar, `SET_ALARM` / `SET_TIMER`, `ACTION_VIEW` with `audio/*` and `video/*`).

#### Scenario: Recommended messengers
- **WHEN** Telegram and WhatsApp are installed
- **THEN** both appear in the messenger «Подходящие» list before unrelated apps

#### Scenario: Recommended clocks
- **WHEN** Google Clock or Xiaomi DeskClock is installed
- **THEN** it appears in the time/clocks «Подходящие» list (known packages and `SET_ALARM` / `SET_TIMER` handlers)

#### Scenario: Recommended local music includes VLC
- **WHEN** VLC (`org.videolan.vlc`) is installed
- **THEN** it appears in the local music «Подходящие» list

#### Scenario: Recommended streaming music includes Spotify and Yandex Music
- **WHEN** Spotify and Yandex Music are installed
- **THEN** both appear in the streaming music «Подходящие» list

#### Scenario: Recommended streaming video includes YouTube and Rutube
- **WHEN** YouTube and Rutube are installed
- **THEN** both appear in the streaming video «Подходящие» list

#### Scenario: Recommended SMS apps
- **WHEN** Google Messages or the AOSP MMS app is installed
- **THEN** it appears in the SMS «Подходящие» list (known packages and `sms:` / `smsto:` handlers)

#### Scenario: Recommended audiobooks
- **WHEN** Voice, Author.Today, or Yandex Books is installed
- **THEN** it appears in the audiobooks «Подходящие» list

#### Scenario: Recommended health includes Mi Fitness
- **WHEN** Mi Fitness (`com.xiaomi.wearable`) is installed
- **THEN** it appears in the health «Подходящие» list

#### Scenario: Ottai matched by package heuristic
- **WHEN** an installed app has `ottai` in its package name or label (even if the exact known package differs)
- **THEN** it appears in the blood glucose «Подходящие» list

#### Scenario: Recommended weather includes Yandex Weather
- **WHEN** Yandex Weather (`ru.yandex.weatherplugin`) is installed
- **THEN** it appears in the weather «Подходящие» list

#### Scenario: Arbitrary app selectable
- **WHEN** the user searches the full installed list
- **THEN** any launchable app can be chosen as the Vox default for that category
