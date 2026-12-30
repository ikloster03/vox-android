## ADDED Requirements

### Requirement: STT language follows effective app locale
Speech recognition SHALL use the effective app locale BCP-47 tag (`en-US` when effective language is `EN`, `ru-RU` when `RU`) for `RecognizerIntent.EXTRA_LANGUAGE` / `EXTRA_LANGUAGE_PREFERENCE` (and equivalent engine configuration).

#### Scenario: English effective locale
- **WHEN** effective language is `EN`
- **THEN** the STT engine is created with language tag `en-US`

#### Scenario: Russian effective locale
- **WHEN** effective language is `RU`
- **THEN** the STT engine is created with language tag `ru-RU`

### Requirement: TTS language follows effective app locale
Text-to-speech initialization SHALL set the synthesizer language to the effective app locale (`en-US` / `ru-RU`). Spoken step highlight phrases and status fallbacks SHALL use copy for that locale.

#### Scenario: TTS switches with preference
- **WHEN** the user changes Language from Russian to English
- **THEN** subsequent TTS utterances use the English locale (and English spoken fallbacks where applicable)
