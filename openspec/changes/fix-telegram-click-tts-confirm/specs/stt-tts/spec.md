## ADDED Requirements

### Requirement: Exclude Third-Party AI RecognitionServices
In automatic ranking the system SHALL treat third-party AI assistant packages that expose a RecognitionService but are not general speech recognizers (notably `ai.x.grok.bot` and `com.anthropic.claude`) as non-STT, the same way Home Assistant is excluded, unless the user explicitly pins that component.

#### Scenario: Grok and Claude packages skipped in auto mode
- **WHEN** candidates include `ai.x.grok.bot` and `com.anthropic.claude` alongside Google Speech Services
- **THEN** auto ranking excludes those AI packages and still prefers Google
