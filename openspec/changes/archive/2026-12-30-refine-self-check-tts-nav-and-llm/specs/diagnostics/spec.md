## ADDED Requirements

### Requirement: Self-Check LLM fields align with Diagnostics
Self-Check LLM stack reporting SHALL use the same configured on-device engine id and active model id sources as the Diagnostics on-device LLM section, so operators do not see `engine=none` when Diagnostics would show `mediapipe-tasks-genai` for an unloaded but configured stack.

#### Scenario: Matching engine id with unloaded engine
- **WHEN** Diagnostics would report `On-device LLM engine: mediapipe-tasks-genai` because the shared engine is null and MediaPipe is the configured engine
- **THEN** Self-Check LLM stack also reports that same engine id rather than `none`
