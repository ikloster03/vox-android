## ADDED Requirements

### Requirement: Diagnostics report TinyASR STT status
Full diagnostics export SHALL include an STT line that distinguishes TinyASR from the system recognizer, including model id and whether the pack is loaded, for example `STT: tinyasr (model=en-ru-uk, loaded=yes)` or `STT: android-speech-recognizer`. When TinyASR models are managed on disk, diagnostics SHALL also expose the count of downloaded STT model packs (PII-free).

#### Scenario: TinyASR active and loaded
- **WHEN** the active STT engine is TinyASR and the model pack is present
- **THEN** the diagnostics header contains `STT: tinyasr` with `model=en-ru-uk` and `loaded=yes`

#### Scenario: System STT
- **WHEN** the active engine is Android SpeechRecognizer
- **THEN** the diagnostics header contains `STT: android-speech-recognizer`
