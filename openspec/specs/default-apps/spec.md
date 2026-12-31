# default-apps Specification

## Purpose

Vox default-app categories and Settings UI so the agent opens the user’s preferred apps without re-asking.

## Requirements

### Requirement: Vox default app categories
The system SHALL persist a per-category Vox default app (independent of Android system defaults) for messenger, SMS, mail, calls/contacts, browser, calendar, tasks, notes, maps, clocks, local/streaming music and video, audiobooks, health, blood glucose, and weather. Each category MAY be a concrete installed app or unset («ask every time»). Stored category ids SHALL stay backward compatible.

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
- **THEN** those selections continue to load after browser and the nine media/health categories are present

#### Scenario: Category coverage includes media and health
- **WHEN** the Settings default-apps screen is opened
- **THEN** categories include browser, local/streaming music and video, SMS, audiobooks, health, blood glucose, and weather in addition to the original communication and planning set

### Requirement: Installed apps catalog
The system SHALL list launchable installed apps (MAIN/LAUNCHER), sorted by label, with known suitable packages ranked into «Подходящие» ahead of the full list. Ranking SHALL use known packages, relevant intent handlers (including browser `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `https` with `MATCH_ALL` when appropriate), and soft label/package heuristics. Search SHALL filter by label (and package). Android 11+ package visibility SHALL be declared via `<queries>`.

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
- **THEN** `<queries>` includes launcher plus relevant intents such as `mailto:`, `sms:`/`smsto:`, `tel:`, `ACTION_SEND`, calendar, `SET_ALARM`/`SET_TIMER`, `ACTION_VIEW` for `audio/*` and `video/*`, and `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `https`

#### Scenario: Recommended browsers include Chrome Vivaldi and Yandex
- **WHEN** Chrome, Vivaldi, and Yandex Browser are installed
- **THEN** they appear in the browser «Подходящие» list before unrelated apps

#### Scenario: Browser intent handlers ranked
- **WHEN** an installed app handles `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `https`
- **THEN** it can appear in the browser «Подходящие» list even if absent from the known-package list

### Requirement: Default apps settings UI grouping
The default-apps settings screen SHALL present the categories in four titled sections — «Связь», «Планирование и работа», «Медиа», «Здоровье и полезное» — using the existing compact Vox settings chrome (`MaterialTheme.colorScheme`, row title+subtitle ≤ 2 lines, TalkBack touch target ≥ 48.dp). Communication SHALL include Browser after Calls and contacts.

#### Scenario: Communication section order
- **WHEN** the user opens «Приложения по умолчанию»
- **THEN** «Связь» lists Messenger, SMS, Mail, Calls and contacts, and Browser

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

### Requirement: Browser default app category
The system SHALL persist a Vox default browser under category id `browser` (`DefaultAppCategory.BROWSER`), independent of the Android system default browser. The category SHALL appear in Settings → «Приложения по умолчанию» under the Communication («Связь») section with localized labels «Браузер» (RU) and «Browser» (EN). Unset SHALL mean ask / system default; an uninstalled stored package SHALL be treated as unset.

#### Scenario: Persist Chrome as browser default
- **WHEN** the user selects Google Chrome as the Vox browser default
- **THEN** `DefaultAppsStore` stores category id `browser` with that package and label and exposes it via `StateFlow`

#### Scenario: Clear browser selection
- **WHEN** the user chooses «Не выбрано (спрашивать)» for browser
- **THEN** that category has no packaged default

#### Scenario: Browser row in Communication section
- **WHEN** the user opens «Приложения по умолчанию»
- **THEN** «Связь» lists Messenger, SMS, Mail, Calls and contacts, and Browser

#### Scenario: Browser legacy ids still load
- **WHEN** storage already contains selections for the previous seventeen category ids
- **THEN** those selections continue to load after `browser` is added

### Requirement: Built-in Vox is the default Tasks app
The system SHALL treat Vox (`ru.vox.assistant`, built-in offline Tasks) as the default selection for `DefaultAppCategory.TASKS` out of the box when the user has not chosen another package. The Settings «Приложения по умолчанию» picker SHALL still allow selecting another installed task manager. Clearing or unsetting TASKS SHALL restore the Vox soft default (not an empty «ask every time» state for this category).

#### Scenario: Fresh install uses Vox for Tasks
- **WHEN** no TASKS package has been stored yet
- **THEN** `DefaultAppsStore.get(TASKS)` / resolve / prompt entries expose `ru.vox.assistant` as the Tasks default

#### Scenario: User overrides to SingularityApp
- **WHEN** the user selects `com.singularityapp` as the Tasks default
- **THEN** that package is persisted and used instead of Vox until changed again

#### Scenario: Known packages rank Vox first for Tasks
- **WHEN** the Tasks picker builds «Подходящие»
- **THEN** `ru.vox.assistant` appears among recommended packages for TASKS

### Requirement: Built-in Vox is the default Notes app
The system SHALL treat Vox (`ru.vox.assistant`, built-in offline Notes) as the default selection for `DefaultAppCategory.NOTES` out of the box when the user has not chosen another package. The Settings «Приложения по умолчанию» picker SHALL still allow selecting another installed notes app. Clearing or unsetting NOTES SHALL restore the Vox soft default (not an empty «ask every time» state for this category).

#### Scenario: Fresh install uses Vox for Notes
- **WHEN** no NOTES package has been stored yet
- **THEN** `DefaultAppsStore.get(NOTES)` / resolve / prompt entries expose `ru.vox.assistant` as the Notes default

#### Scenario: User overrides to Evernote
- **WHEN** the user selects `com.evernote` as the Notes default
- **THEN** that package is persisted and used instead of Vox until changed again

#### Scenario: Known packages rank Vox first for Notes
- **WHEN** the Notes picker builds «Подходящие»
- **THEN** `ru.vox.assistant` appears among recommended packages for NOTES

### Requirement: Self-Check can evaluate default-app assignment readiness
`DefaultAppsStore` resolution (including soft defaults and installed-package checks) SHALL be usable by Self-Check to compute assigned / missing / uninstalled category id lists without exposing app labels or other PII in Self-Check notes.

#### Scenario: Uninstalled package treated as gap
- **WHEN** a stored messenger package is no longer installed
- **THEN** Self-Check lists `messenger` under `uninstalled` (and not as a successful assignment)
