## ADDED Requirements

### Requirement: Selectable TinyASR on-device STT engine
The system SHALL offer TinyASR as a selectable STT engine alongside `android-speech-recognizer` when the arm64 native library loads and the `tinyasr-en-ru-uk` model pack is downloaded. Selection SHALL be persisted in model preferences. When the library cannot load or the model pack is missing, the system SHALL fall back to `android-speech-recognizer`, log a clear reason, and MUST NOT crash. A change of engine SHALL apply on the next listen request without recreating the screen.

#### Scenario: Model fails to load
- **WHEN** TinyASR cannot load the downloaded model at the start of a listen request
- **THEN** the microphone is released and the same request is served by `android-speech-recognizer`

#### Scenario: TinyASR selected with model and library ready
- **WHEN** the user selects TinyASR and `en-ru-uk` plus Silero VAD files are present and `libvox_tinyasr` loads
- **THEN** `AssistRuntime.createStt` returns an engine with id `tinyasr` that produces partial and final transcripts from microphone PCM

#### Scenario: Native library missing falls back
- **WHEN** TinyASR is preferred but `System.loadLibrary` fails
- **THEN** the effective engine is `android-speech-recognizer` and diagnostics/logs state the load failure reason

### Requirement: TinyASR model pack downloaded on demand
The system SHALL download `en-ru-uk.tzf.gz` and companion `silero_vad.onnx.gz` from a pinned Hugging Face revision on demand into the app files directory, verify exact size and SHA-256, decompress for TinyASR, and expose progress/cancel/delete in the Models UI. The ASR pack MUST NOT be bundled in the APK.

#### Scenario: Download completes with integrity
- **WHEN** the user downloads TinyASR on an unmetered network (or Wi-Fi guard disabled)
- **THEN** both decompressed files exist under `filesDir/models/tinyasr-en-ru-uk/` and the catalog state is `Downloaded`

#### Scenario: Integrity failure rejects pack
- **WHEN** the downloaded gzip SHA-256 does not match the catalog expectation
- **THEN** partial files are deleted and the UI shows an error state (not Downloaded)

### Requirement: TinyASR single-utterance recognition
TinyASR listening SHALL stream partial results and end the utterance once TinyASR commits the sentence through its end-of-turn or VAD logic. Listening SHALL also end after bounded periods without speech, without changes, and at a maximum length. The final transcript SHALL come from the full-context pass. Silence SHALL produce the same no-speech error as system STT. Logs SHALL contain timings and lengths only.

#### Scenario: Provisional end-of-turn
- **WHEN** TinyASR emits a provisional `eou` and the speaker continues
- **THEN** listening continues until a sentence is committed with no open words

#### Scenario: No speech
- **WHEN** no speech is heard within the no-speech limit
- **THEN** the microphone is released and the listener receives a no-speech error

### Requirement: TinyASR respects STT session and mic lifecycle
TinyASR listening SHALL use AudioRecord only while the assistant/chat listen gate is active, SHALL release AudioRecord and the native session in `finally` on stop/destroy/error/cancel, SHALL invalidate the session generation so late native callbacks are dropped, and SHALL NOT auto-restart after TTS or task completion.

#### Scenario: Stop releases capture
- **WHEN** `stopListening` or `destroy` is called during a TinyASR session
- **THEN** AudioRecord is stopped and released, the native session is freed, audio focus is abandoned, and a late partial/final for that session id is ignored

### Requirement: Self-Check Local STT exercises TinyASR without microphone
When the TinyASR model pack is downloaded, Self-Check Local STT SHALL load the native pipeline and run recognition on a short bundled/synthetic PCM buffer without opening the microphone, reporting `PASS` or `FAIL` with `engine=tinyasr model=en-ru-uk initMs=…`. When the pack is not downloaded, the step SHALL `SKIP` with `reason=not_downloaded`, even if legacy Whisper/GigaAM weights exist. The probe SHALL run off the main thread.

#### Scenario: Not downloaded skips
- **WHEN** Self-Check runs and TinyASR files are absent
- **THEN** Local STT is `SKIP` with `reason=not_downloaded`

#### Scenario: Downloaded probe without mic
- **WHEN** Self-Check probes a downloaded TinyASR pack
- **THEN** no microphone is opened, the native session is freed, and the note includes `engine=tinyasr model=en-ru-uk` and `initMs`

## MODIFIED Requirements

### Requirement: STT language follows effective app locale
Speech recognition SHALL use the effective app locale BCP-47 tag (`en-US` when effective language is `EN`, `ru-RU` when `RU`) for `RecognizerIntent.EXTRA_LANGUAGE` / `EXTRA_LANGUAGE_PREFERENCE` (and equivalent engine configuration). For TinyASR, the session language code SHALL be `en` or `ru` accordingly (a single TinyASR language code per session).

#### Scenario: English effective locale
- **WHEN** effective language is `EN`
- **THEN** the STT engine is created with language tag `en-US` (TinyASR session language `en`)

#### Scenario: Russian effective locale
- **WHEN** effective language is `RU`
- **THEN** the STT engine is created with language tag `ru-RU` (TinyASR session language `ru`)
