## ADDED Requirements

### Requirement: Self-Check may smoke-test a downloaded on-device model
Self-Check SHALL be allowed to call `OnDeviceLlmEngine.ensureLoaded` / `generate` for a short deterministic prompt against a downloaded model file, with cancellation on timeout, without requiring cloud credentials. Production inference contracts (background dispatcher, unload/OOM recovery) remain unchanged for normal chat use.

#### Scenario: Timed smoke does not require API key
- **WHEN** a local `.task` model is downloaded and cloud API key is blank
- **THEN** Self-Check can still attempt on-device smoke inference and report PASS/FAIL/SKIP independently of the cloud LLM stack check
