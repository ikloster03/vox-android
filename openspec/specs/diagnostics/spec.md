# diagnostics Specification

## Purpose

Diagnostic logging and export for agent turns, tool results, and device automation failures.

## Requirements

### Requirement: Memory And Context Diagnostic Dump
The Diagnostics screen SHALL be able to export a memory/context dump that includes: memory facts (count, source, category, text), action recipes (title/trigger, package, step count, success/fail counts, enabled), configured default apps (category + package), and chat context (stored turn count, LLM window size, last N turns). The dump MUST NOT include LLM API keys or other secrets.

#### Scenario: Copy memory dump without secrets
- **WHEN** the user copies the memory/context dump from Diagnostics
- **THEN** the clipboard text contains facts/recipes/default-apps/chat sections and does not contain `api_key` values or provider secret headers

#### Scenario: Dump included in full diagnostics export
- **WHEN** the user copies or shares the full diagnostics report
- **THEN** the report includes the memory/context dump section in addition to the log buffer

### Requirement: Persist and export last crash
The app SHALL install a chained `UncaughtExceptionHandler` that writes the latest crash timestamp, thread name, exception message, and stacktrace to a small file under the app files directory (`last_crash.txt`). `=== Vox diagnostics ===` MUST include a `--- Last crash ---` section when a crash file exists. Export MUST NOT include secrets. Clearing/rotating the last-crash file after a successful export or explicit clear is allowed.

#### Scenario: Crash survives restart
- **WHEN** the process dies with an uncaught exception and the user later copies diagnostics
- **THEN** the report contains `--- Last crash ---` with the exception message/stack from the previous process

#### Scenario: Handler chains to the default
- **WHEN** the custom handler records a crash
- **THEN** it still invokes the previous/default `UncaughtExceptionHandler` so system crash reporting is not broken

### Requirement: Report Accessibility settings vs live bind state
Diagnostics SHALL report both whether Vox Accessibility is enabled in Android Settings and whether `VoxAccessibilityService` is currently bound (`service=active` vs `service=NOT_ACTIVE — rebound needed`).

#### Scenario: Settings on but service dead
- **WHEN** Accessibility is enabled in Settings but `VoxAccessibilityService.instance` is null
- **THEN** the diagnostics header shows Accessibility on with an explicit NOT_ACTIVE / rebound-needed marker

### Requirement: Anonymized on-device self-check export
In addition to the existing Diagnostics memory/context dump (which may include fact text for the owner), Self-Check export SHALL produce a separate anonymized report file that is safe to share with an external AI agent. Self-Check export MUST apply `SelfCheckRedactor` to the full document and MUST NOT reuse the memory/context dump verbatim.

#### Scenario: Self-check share excludes memory text
- **WHEN** the user shares a Self-Check report while memory facts exist
- **THEN** the shared file includes fact/recipe counts at most and does not include fact text or recipe triggers

#### Scenario: Self-check share excludes API keys
- **WHEN** an API key is configured
- **THEN** the Self-Check report shows `configured=yes` (or equivalent) with provider/model names and never the key value

### Requirement: Self-Check LLM fields align with Diagnostics
Self-Check LLM stack reporting SHALL use the same configured on-device engine id and active model id sources as the Diagnostics on-device LLM section, so operators do not see `engine=none` when Diagnostics would show `mediapipe-tasks-genai` for an unloaded but configured stack.

#### Scenario: Matching engine id with unloaded engine
- **WHEN** Diagnostics would report `On-device LLM engine: mediapipe-tasks-genai` because the shared engine is null and MediaPipe is the configured engine
- **THEN** Self-Check LLM stack also reports that same engine id rather than `none`

### Requirement: Self-Check report includes default-apps and local-model smoke lines
Anonymized Self-Check export SHALL include the Default apps, On-device LLM smoke, and Local STT check rows after `SelfCheckRedactor`. Lines MUST contain only category slugs, counts, engine/model ids, latencies, and redacted error classes — never API keys, HF tokens, absolute personal paths as user content, raw LLM responses, or STT transcripts.

#### Scenario: Export after local smoke
- **WHEN** a finished run includes On-device LLM `PASS` and Local STT `WARN runtime=not_ready`
- **THEN** the shared `.txt` report contains those statuses and technical fields without secrets or personal text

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
