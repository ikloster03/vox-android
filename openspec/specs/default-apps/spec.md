# default-apps Specification

## Purpose

Vox default-app categories and Settings UI so the agent opens the user’s preferred apps without re-asking.

## Requirements

### Requirement: Vox default app categories
The system SHALL persist a per-category Vox default app (independent of Android system defaults) for messenger, SMS, mail, calls/contacts, calendar, tasks, notes, maps, clocks, local/streaming music and video, audiobooks, health, blood glucose, and weather. Each category MAY be a concrete installed app or unset («ask every time»). Stored category ids SHALL stay backward compatible.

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

#### Scenario: Category coverage includes media and health
- **WHEN** the Settings default-apps screen is opened
- **THEN** categories include local/streaming music and video, SMS, audiobooks, health, blood glucose, and weather in addition to the original communication and planning set

### Requirement: Installed apps catalog
The system SHALL list launchable installed apps (MAIN/LAUNCHER), sorted by label, with known suitable packages ranked into «Подходящие» ahead of the full list. Ranking SHALL use known packages, relevant intent handlers, and soft label/package heuristics. Search SHALL filter by label (and package). Android 11+ package visibility SHALL be declared via `<queries>`.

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

#### Scenario: Queries cover messaging media and alarms
- **WHEN** the app is installed on Android 11+
- **THEN** `<queries>` includes launcher plus relevant intents such as `mailto:`, `sms:`/`smsto:`, `tel:`, `ACTION_SEND`, calendar, `SET_ALARM`/`SET_TIMER`, and `ACTION_VIEW` for `audio/*` and `video/*`

### Requirement: Default apps settings UI grouping
The default-apps settings screen SHALL present the seventeen categories in four titled sections — «Связь», «Планирование и работа», «Медиа», «Здоровье и полезное» — using the existing compact Vox settings chrome (`MaterialTheme.colorScheme`, row title+subtitle ≤ 2 lines, TalkBack touch target ≥ 48.dp).

#### Scenario: Communication section order
- **WHEN** the user opens «Приложения по умолчанию»
- **THEN** «Связь» lists Messenger, SMS, Mail, Calls and contacts

#### Scenario: Media section lists five media categories
- **WHEN** the user opens «Приложения по умолчанию»
- **THEN** «Медиа» lists local music, streaming music, local video, streaming video, and audiobooks

### Requirement: Known Packages Include Ottai Seas And Fitbit
`DefaultAppKnownPackages` / `InstalledAppsCatalog` recommended lists SHALL include `com.ottai.seas` under blood glucose and `com.fitbit.FitbitMobile` under health and fitness.

#### Scenario: Ottai Seas recommended for blood glucose
- **WHEN** `com.ottai.seas` is installed
- **THEN** it appears in recommended apps for the blood glucose category

#### Scenario: Fitbit recommended for health
- **WHEN** `com.fitbit.FitbitMobile` is installed
- **THEN** it appears in recommended apps for the health and fitness category
