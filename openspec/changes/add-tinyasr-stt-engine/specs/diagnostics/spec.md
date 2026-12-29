## ADDED Requirements

### Requirement: Diagnostics report TinyASR STT status
Full diagnostics export SHALL include an STT line that distinguishes TinyASR from the system recognizer, including model name and whether the model is loaded in memory, for example `STT: tinyasr (model=en-ru-uk, loaded=yes)` or `STT: android-speech-recognizer`. Diagnostics SHALL also expose the count of downloaded STT model packs (PII-free).

#### Scenario: TinyASR active and loaded
- **WHEN** the active STT engine is TinyASR and the model is in memory
- **THEN** the diagnostics header contains `STT: tinyasr (model=en-ru-uk, loaded=yes)`

#### Scenario: TinyASR selected before first use
- **WHEN** the active STT engine is TinyASR and the model is not in memory
- **THEN** the diagnostics header contains `STT: tinyasr (model=en-ru-uk, loaded=no)`

#### Scenario: System STT
- **WHEN** the active engine is Android SpeechRecognizer
- **THEN** the diagnostics header contains `STT: android-speech-recognizer`
