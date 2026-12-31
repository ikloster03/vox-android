# stt-tts

## Purpose

Speech recognition resilience and TTS completion policy.

## Requirements

### Requirement: RecognitionService Preference Order
In automatic mode the system SHALL prefer Google Speech Services over Google Search over AiAi (Android System Intelligence), and SHALL never bind to the host app's own RecognitionService stub for real STT.

#### Scenario: Google TTS ranks above AiAi
- **WHEN** both `com.google.android.tts` and `com.google.android.as` are installed
- **THEN** ranking selects Google Speech Services first

### Requirement: Rotate On Weak Match
The system SHALL rotate to the next ranked RecognitionService after `ERROR_NO_MATCH` (and related language/server weak-match errors) when alternatives remain.

#### Scenario: NO_MATCH with alternatives rotates
- **WHEN** STT returns `ERROR_NO_MATCH` and other external services remain
- **THEN** the engine rotates after the configured rotation delay policy

### Requirement: Hard Reset On Sticky Recognizer Errors
The system SHALL hard-reset (`cancel` + `destroy` + recreate) and retry on `ERROR_RECOGNIZER_BUSY` / `ERROR_SERVER_DISCONNECTED` / `ERROR_CLIENT` up to the configured retry budget.

#### Scenario: BUSY is recoverable
- **WHEN** startListening fails with `ERROR_RECOGNIZER_BUSY` and retries remain
- **THEN** `shouldRetry` is true and delay follows the retry policy

### Requirement: TTS Done Fallback Timeout
If TTS never fires `onDone`, the system SHALL use a deterministic text-length-based fallback timeout of at least 15 seconds (scaling with text length) capped by a high max bound, and SHALL NOT mark speak-done while `TextToSpeech.isSpeaking` is still true.

#### Scenario: Fallback scales then caps
- **WHEN** spoken text length grows
- **THEN** fallback timeout increases from a ≥15s floor until `TTS_DONE_FALLBACK_MAX_MS`

#### Scenario: Still speaking delays fallback
- **WHEN** the estimated timeout elapses but TTS is still speaking
- **THEN** the system waits until speaking ends (or the absolute max) before marking speak-done

### Requirement: Skip Non-STT RecognitionServices
Automatic RecognitionService ranking SHALL exclude packages that are not general speech recognizers (for example Home Assistant Companion), so rotation after weak-match errors does not land on them.

#### Scenario: Home Assistant not auto-ranked
- **WHEN** candidates include `io.homeassistant.companion.android.minimal` alongside Google Speech Services
- **THEN** auto ranking omits the Home Assistant package

### Requirement: Rotate On Insufficient Permissions
`ERROR_INSUFFICIENT_PERMISSIONS` SHALL trigger service rotation when alternatives remain, and SHALL NOT consume the same-service recoverable retry budget.

#### Scenario: Permissions error rotates immediately
- **WHEN** STT returns `ERROR_INSUFFICIENT_PERMISSIONS` and other external services remain
- **THEN** `shouldRotateService` is true and `shouldRetry` is false

### Requirement: STT Session Invalidation On Stop
The system SHALL invalidate the active STT session generation on `stopListening`, `hardReset`, and `destroy`, and SHALL drop any late `onResults` / `onPartialResults` / `onEndOfSpeech` / `onError` callbacks whose session token no longer matches. Dropped callbacks SHALL NOT be delivered to the caller and SHALL NOT trigger another `startListening`.

#### Scenario: Late result after stop is dropped
- **WHEN** STT was stopped or destroyed and a delayed `onResults` arrives for the previous session id
- **THEN** the engine logs a drop diagnostic and does not invoke `onFinalResult` on the previous listener

#### Scenario: Stop releases recognizer and focus
- **WHEN** `stopListening` or `destroy` is called
- **THEN** the recognizer is cancelled (and destroyed on `destroy`/`hardReset`), audio focus is abandoned, and diagnostics include `STT: stop reason=…` or `STT: destroy`

### Requirement: UI Listen Gate
Overlay and Chat UI layers SHALL keep a listen-generation token so that after stop/dismiss/submit, late STT callbacks are ignored and never submitted to the agent as a new or continued task.

#### Scenario: Chat mic off after send
- **WHEN** the user finishes a voice phrase in Chat and it is submitted
- **THEN** listening stops immediately and a late final result for that listen generation is ignored

### Requirement: STT language follows effective app locale
Speech recognition SHALL use the effective app locale BCP-47 tag (`en-US` when effective language is `EN`, `ru-RU` when `RU`) for `RecognizerIntent.EXTRA_LANGUAGE` / `EXTRA_LANGUAGE_PREFERENCE` (and equivalent engine configuration). For TinyASR, the session language code SHALL be `en` or `ru` accordingly (a single TinyASR language code per session).

#### Scenario: English effective locale
- **WHEN** effective language is `EN`
- **THEN** the STT engine is created with language tag `en-US` (TinyASR session language `en`)

#### Scenario: Russian effective locale
- **WHEN** effective language is `RU`
- **THEN** the STT engine is created with language tag `ru-RU` (TinyASR session language `ru`)

### Requirement: TTS language follows effective app locale
Text-to-speech initialization SHALL set the synthesizer language to the effective app locale (`en-US` / `ru-RU`). Spoken step highlight phrases and status fallbacks SHALL use copy for that locale.

#### Scenario: TTS switches with preference
- **WHEN** the user changes Language from Russian to English
- **THEN** subsequent TTS utterances use the English locale (and English spoken fallbacks where applicable)

### Requirement: Exclude Third-Party AI RecognitionServices
In automatic ranking the system SHALL treat third-party AI assistant packages that expose a RecognitionService but are not general speech recognizers (notably `ai.x.grok.bot` and `com.anthropic.claude`) as non-STT, the same way Home Assistant is excluded, unless the user explicitly pins that component.

#### Scenario: Grok and Claude packages skipped in auto mode
- **WHEN** candidates include `ai.x.grok.bot` and `com.anthropic.claude` alongside Google Speech Services
- **THEN** auto ranking excludes those AI packages and still prefers Google

### Requirement: Self-Check local STT probe never holds the mic
A Self-Check local/offline STT readiness probe MUST NOT call `startListening` / keep a RecognitionService session open. File validation and engine init/destroy (or equivalent readiness) are allowed; audio focus and mic capture MUST be abandoned in `finally` if accidentally acquired.

#### Scenario: Probe without listening
- **WHEN** Self-Check validates a downloaded Whisper/GigaAM file (or attempts engine init)
- **THEN** no lasting STT listening session remains after the check completes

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
