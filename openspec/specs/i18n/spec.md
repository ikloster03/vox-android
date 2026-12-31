# i18n Specification

## Purpose

English/Russian localization with system-follow default and Android per-app language support.

## Requirements

### Requirement: Supported app languages
The system SHALL support English (`en`) and Russian (`ru`) as first-class application languages. Default resource folder `res/values/` SHALL contain English strings (fallback). Russian strings SHALL live in `res/values-ru/`. The app SHALL declare both locales in `res/xml/locales_config.xml` and reference it via `android:localeConfig` on the application.

#### Scenario: Non-Russian system locale uses English resources
- **WHEN** the language preference is System and the device locale is `de_DE` (or any non-`ru*` locale)
- **THEN** UI strings resolve from the English default resources

#### Scenario: Russian system locale uses Russian resources
- **WHEN** the language preference is System and the device locale is `ru_RU` (or any `ru*` locale)
- **THEN** UI strings resolve from `values-ru`

### Requirement: Language preference persistence
The system SHALL persist an `AppLanguage` preference of `SYSTEM`, `EN`, or `RU` (default `SYSTEM`). Changing the preference SHALL apply the locale immediately via `AppCompatDelegate.setApplicationLocales` (and Activity `attachBaseContext` locale wrapping) and SHALL survive process restart without requiring `AppCompatActivity`.

#### Scenario: Persist System preference
- **WHEN** the user selects System and restarts the process
- **THEN** the preference remains System and effective language again follows the device locale with English fallback

### Requirement: Effective language resolve
Effective language resolve SHALL be pure and testable: `SYSTEM` + system `ru*` → `RU`; `SYSTEM` + any other system language → `EN`; explicit `EN` → `EN`; explicit `RU` → `RU`.

#### Scenario: Explicit English overrides Russian system
- **WHEN** the device locale is `ru_RU` and the user selects English
- **THEN** effective language is `EN` and UI/STT/TTS/agent use English

#### Scenario: German system falls back to English
- **WHEN** preference is System and device locale is `de_DE`
- **THEN** effective language is `EN`

### Requirement: Settings Language screen
The Settings hub SHALL expose a Language destination with three options (System, English, Русский) in compact Vox styling (`MaterialTheme.colorScheme` only, TalkBack targets ≥ 48.dp). Selecting an option SHALL update the preference and apply the locale without requiring a full architecture migration to `AppCompatActivity` when the app uses `ComponentActivity`.

#### Scenario: Open Language from hub
- **WHEN** the user opens Settings → Language
- **THEN** the three options are listed and the current preference is indicated

### Requirement: Resource key parity
English and Russian `strings.xml` files for each module that ships localized UI SHALL contain the same string keys and matching format placeholders (`%s`, `%d`, `%1$s`, …).

#### Scenario: Parity unit test
- **WHEN** unit tests compare `values/strings.xml` and `values-ru/strings.xml`
- **THEN** every key exists in both files with matching format specifier sets

### Requirement: Self-Check RU and EN strings
Self-Check UI strings (hub title/hint, Run, Stop, Share report, status labels, empty/idle hints, TalkBack descriptions) SHALL exist in English (`res/values/`) and Russian (`res/values-ru/`).

#### Scenario: Russian locale shows Режим проверки
- **WHEN** the effective language is RU
- **THEN** the Settings hub row title is «Режим проверки» and primary actions use Russian labels

#### Scenario: English locale shows Self-Check
- **WHEN** the effective language is EN
- **THEN** the Settings hub row title is «Self-Check» and primary actions use English labels

### Requirement: Self-Check default-apps preflight and new check titles are localized
Self-Check preflight copy (banner body, configure action) and new check display titles for Default apps / On-device LLM / Local STT SHALL be available in Russian and English via string resources.

#### Scenario: Russian preflight action
- **WHEN** the effective locale is RU and defaults are missing
- **THEN** the action label is «Назначить приложения»

### Requirement: TinyASR Models UI copy in RU and EN
Models / STT settings for TinyASR (engine titles, download row, runtime-unavailable hints, attribution note) SHALL be available via Russian and English string resources.

#### Scenario: English Models screen
- **WHEN** effective language is `EN`
- **THEN** TinyASR engine selector and download actions use English strings

#### Scenario: Russian Models screen
- **WHEN** effective language is `RU`
- **THEN** TinyASR engine selector and download actions use Russian strings
