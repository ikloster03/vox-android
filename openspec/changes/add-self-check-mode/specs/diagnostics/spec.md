## ADDED Requirements

### Requirement: Anonymized on-device self-check export
In addition to the existing Diagnostics memory/context dump (which may include fact text for the owner), Self-Check export SHALL produce a separate anonymized report file that is safe to share with an external AI agent. Self-Check export MUST apply `SelfCheckRedactor` to the full document and MUST NOT reuse the memory/context dump verbatim.

#### Scenario: Self-check share excludes memory text
- **WHEN** the user shares a Self-Check report while memory facts exist
- **THEN** the shared file includes fact/recipe counts at most and does not include fact text or recipe triggers

#### Scenario: Self-check share excludes API keys
- **WHEN** an API key is configured
- **THEN** the Self-Check report shows `configured=yes` (or equivalent) with provider/model names and never the key value
