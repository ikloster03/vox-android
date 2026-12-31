# self-check Specification

## Purpose

On-device Self-Check mode that runs a safe, non-destructive subsystem suite and exports a redacted shareable report with no tasks, notes, chat, contacts, or secrets.

## Requirements

### Requirement: Self-Check Settings entry
The system SHALL expose a Settings destination «Режим проверки» / «Self-Check» adjacent to App Explorer, with Run and Stop actions.

#### Scenario: Launch from Settings
- **WHEN** the user opens Settings and taps Self-Check, then Run
- **THEN** the suite starts on device without leaving Settings permanently

#### Scenario: Cancel mid-run
- **WHEN** the user taps Stop while a check is RUNNING
- **THEN** further checks abort and cleanup runs for overlay and synthetic records

### Requirement: Live Self-Check progress UI
The Self-Check screen SHALL show compact ≤2-line TalkBack-accessible rows with status `PENDING` | `RUNNING` | `PASS` | `WARN` | `FAIL` | `SKIP`, duration ms, and a concise note. After completion it SHALL show PASS/WARN/FAIL/SKIP counts and a Share report action.

#### Scenario: Share after completion
- **WHEN** a run finishes and the user taps Share report
- **THEN** a `.txt` report is written under the FileProvider cache path and the Android Share sheet opens

#### Scenario: TalkBack stays concise
- **WHEN** TalkBack focuses a check row
- **THEN** it announces name, status, and short note without reading raw log dumps

### Requirement: Safe non-destructive check suite
`SelfCheckRunner` SHALL run a deterministic suite that MUST NOT send messages, place calls, mutate real user Tasks/Notes/Memory/Chat, or open personal apps.

#### Scenario: Synthetic task cleanup on failure
- **WHEN** the Tasks check creates a `__vox_self_check_<uuid>__` task and a later assertion throws
- **THEN** the synthetic task is deleted in `finally` and no real user tasks are modified

#### Scenario: Overlay cleanup when a11y inactive
- **WHEN** Accessibility service is not active
- **THEN** the overlay check records FAIL or WARN with `service=NOT_ACTIVE` and leaves no attached overlay

### Requirement: Safe navigation metrics-only screen read
When Accessibility is active, Self-Check SHALL open only system/safe targets (Settings or Clock), wait to settle, verify structural `read_screen` metrics, return to Vox, and MUST hide overlay in `finally`.

#### Scenario: Screen read is metrics-only
- **WHEN** safe navigation reads another app's screen
- **THEN** the check note/report includes `targetPkg`, `windowsCount`, `nodesCount`, `settleMs`, `settled` only and MUST NOT include raw UI text

### Requirement: Strict PII-free SelfCheckRedactor
Every exported report section and log line MUST pass through `SelfCheckRedactor` before write/share. Reports MUST NEVER include memory/chat/task/note/contact content, raw screen text, API keys, tokens, phones, emails, IPs, or personal URL paths.

#### Scenario: Dirty log tail is scrubbed
- **WHEN** the log buffer contains a phone number, email, `sk-…` key, and a quoted personal sentence
- **THEN** the exported file contains none of those values while keeping tags, package names, and stack frames readable

#### Scenario: Memory section is counts-only
- **WHEN** the Memory check runs with stored facts and recipes
- **THEN** the report lists counts only and never fact or recipe trigger/title text

### Requirement: Self-Check report file shape
The exported filename SHALL match `vox-self-check-YYYYMMDD-HHmmss.txt` and include device/version header, per-check statuses/latencies/codes, summary counts, and redacted log/crash tails.

#### Scenario: Header includes safe device fields
- **WHEN** a report is formatted
- **THEN** it includes app version, Android SDK, manufacturer/model, locale/timezone, and timestamp without secrets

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

### Requirement: Default apps preflight on Self-Check screen
Before Run, the Self-Check screen SHALL evaluate every Vox `DefaultAppCategory` for assigned+installed resolution and show a compact preflight banner with category slugs plus a Default apps navigation action when gaps exist. Run SHALL remain available with gaps.

#### Scenario: Banner when messenger unassigned
- **WHEN** the user opens Self-Check and messenger has no assigned installed package
- **THEN** the preflight banner lists `messenger` (among any other gaps) and offers «Назначить приложения» / «Configure default apps»

#### Scenario: Banner hidden when all resolved
- **WHEN** every category resolves to an installed (or Vox built-in) package
- **THEN** the preflight banner is not shown

### Requirement: Default apps Self-Check step
`SelfCheckRunner` SHALL include an early Default apps check reporting `assigned=<N>/<total>`, `missing=[…]`, and `uninstalled=[…]` as category slugs only (no PII). Status SHALL be `PASS` when complete, otherwise `WARN`.

#### Scenario: Partial assignment is WARN
- **WHEN** clocks is assigned and installed but mail is unassigned
- **THEN** the Default apps check is `WARN` with `missing` containing `mail` and `assigned` less than `total`

### Requirement: On-device LLM smoke Self-Check step
Self-Check SHALL smoke-test a downloaded on-device LLM with timed background inference, or `SKIP` when none are downloaded. Notes MUST expose only slug/engine/latency/responseLen or a redacted error class — never raw prompt/response — and MUST NOT crash the runner.

#### Scenario: Not downloaded skips
- **WHEN** on-device LLM `downloadedCount` is 0
- **THEN** the On-device LLM check is `SKIP` with `reason=not_downloaded`

#### Scenario: Smoke success
- **WHEN** a model is downloaded and smoke inference returns non-empty text within the timeout
- **THEN** the check is `PASS` with model slug, engine id, latency, and response length only

#### Scenario: Smoke failure is contained
- **WHEN** the engine throws, times out, or returns empty text
- **THEN** the check is `FAIL` with a redacted error class/code and the suite continues

### Requirement: Local STT Self-Check step
Self-Check SHALL validate downloaded local STT model files and run an init/readiness probe without microphone capture, releasing resources in `finally`. Status SHALL be `PASS`, `WARN` (`runtime=not_ready`), `FAIL`, or `SKIP` (`reason=not_downloaded`); Voice system RecognitionService resolution MUST remain intact.

#### Scenario: No local STT download skips
- **WHEN** no downloadable STT model file is on disk
- **THEN** Local STT is `SKIP` with `reason=not_downloaded` and Voice still reports system STT package resolution

#### Scenario: Init always releases
- **WHEN** Local STT probes a downloaded model
- **THEN** any recognizer/engine resources are released in `finally` and the microphone is not left open
