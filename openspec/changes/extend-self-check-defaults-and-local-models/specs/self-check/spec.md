## ADDED Requirements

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
