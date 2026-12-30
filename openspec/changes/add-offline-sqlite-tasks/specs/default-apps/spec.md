## ADDED Requirements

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
