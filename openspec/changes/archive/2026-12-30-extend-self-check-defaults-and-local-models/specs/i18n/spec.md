## ADDED Requirements

### Requirement: Self-Check default-apps preflight and new check titles are localized
Self-Check preflight copy (banner body, configure action) and new check display titles for Default apps / On-device LLM / Local STT SHALL be available in Russian and English via string resources.

#### Scenario: Russian preflight action
- **WHEN** the effective locale is RU and defaults are missing
- **THEN** the action label is «Назначить приложения»
