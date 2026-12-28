## ADDED Requirements

### Requirement: Self-Check report includes default-apps and local-model smoke lines
Anonymized Self-Check export SHALL include the Default apps, On-device LLM smoke, and Local STT check rows after `SelfCheckRedactor`. Lines MUST contain only category slugs, counts, engine/model ids, latencies, and redacted error classes — never API keys, HF tokens, absolute personal paths as user content, raw LLM responses, or STT transcripts.

#### Scenario: Export after local smoke
- **WHEN** a finished run includes On-device LLM `PASS` and Local STT `WARN runtime=not_ready`
- **THEN** the shared `.txt` report contains those statuses and technical fields without secrets or personal text
