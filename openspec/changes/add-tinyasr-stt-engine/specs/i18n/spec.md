## ADDED Requirements

### Requirement: TinyASR Models UI copy in RU and EN
Models / STT settings for TinyASR (engine titles, download row, runtime-unavailable hints, attribution note) SHALL be available via Russian and English string resources.

#### Scenario: English Models screen
- **WHEN** effective language is `EN`
- **THEN** TinyASR engine selector and download actions use English strings

#### Scenario: Russian Models screen
- **WHEN** effective language is `RU`
- **THEN** TinyASR engine selector and download actions use Russian strings
