## ADDED Requirements

### Requirement: Self-Check TTS prefers live session engine
When probing Voice STT/TTS, Self-Check SHALL reuse the app's already-initialized live session TTS for the active locale when it is ready, and MUST report `tts=ok` with `source=session` without constructing a competing `TextToSpeech` instance. When no live session TTS is ready, Self-Check SHALL construct `TextToSpeech` on the main thread, wait up to approximately 5 seconds for init, set the active locale, and MUST call `shutdown()` on the main thread in `finally`.

#### Scenario: Session TTS already ready
- **WHEN** Self-Check Voice runs and the live `AgentSession` TTS is initialized for the active locale
- **THEN** the Voice check reports `tts=ok` with `source=session` and does not start a second TTS engine

#### Scenario: Cold TTS init on Main with cleanup
- **WHEN** no live session TTS is ready and a cold probe is required
- **THEN** Self-Check creates `TextToSpeech` on the main thread with a timeout of about 5 seconds and shuts it down on the main thread even if init fails or times out

### Requirement: Self-Check safe-nav ignores SystemUI settle targets
When waiting for a safe navigation target to settle, Self-Check MUST ignore `com.android.systemui`, the Vox own package, IME/keyboard packages, and OEM system overlay plugins (including `com.miui.systemui*` / `miui.systemui.plugin`). Self-Check SHALL poll up to approximately 2.5–3 seconds for the launched target package (or another real non-SystemUI application package) with `nodes > 0`, and SHALL record the real `targetPkg`, `windowsCount`, `nodesCount`, and `settleMs`.

#### Scenario: Real Settings settle is PASS
- **WHEN** accessibility reports `com.android.settings` (or another launched safe target) with `nodes > 0` within the settle window
- **THEN** the check is PASS with that `targetPkg` and positive `settleMs` / node counts

#### Scenario: SystemUI-only snapshot is WARN
- **WHEN** safe nav launches Settings/Clock but accessibility only reports `com.android.systemui` (or own package) with nodes after the settle timeout
- **THEN** the check status is WARN (not PASS) and the note still includes structural metrics only

### Requirement: Self-Check safe-nav returns without Back storms
When returning to Vox after safe navigation, Self-Check SHALL bring Vox to the foreground via activity flags (`REORDER_TO_FRONT` / `SINGLE_TOP`) and MAY press Back at most once while the foreground package is not Vox. It MUST NEVER press Back once the foreground package is already `ru.vox.assistant`.

#### Scenario: Return stops Back inside Vox
- **WHEN** Self-Check returns to Vox after safe nav and the foreground package is already `ru.vox.assistant`
- **THEN** no further global Back presses are performed

### Requirement: Self-Check LLM stack reports configured on-device engine
The LLM stack Self-Check note SHALL report the configured on-device engine id (for example `mediapipe-tasks-genai`) and the active on-device model slug consistently with Diagnostics, even when the on-device engine has not been lazily loaded yet. The report MUST NOT include API keys, HF tokens, or other secrets.

#### Scenario: Engine reported before lazy load
- **WHEN** on-device mode is `HYBRID_FALLBACK`, at least one model is downloaded, and the shared engine instance is still null
- **THEN** Self-Check still reports `engine=mediapipe-tasks-genai` (or the configured engine id) and the active model slug (or `none`) without inventing secrets
