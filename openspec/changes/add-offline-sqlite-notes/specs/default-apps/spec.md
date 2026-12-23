## ADDED Requirements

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
