## ADDED Requirements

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
