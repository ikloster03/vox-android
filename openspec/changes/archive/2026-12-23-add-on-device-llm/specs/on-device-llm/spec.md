## ADDED Requirements

### Requirement: On-device inference engine abstraction
The system SHALL provide an `OnDeviceLlmEngine` abstraction that loads a model from app-private storage, generates text on a background dispatcher, supports cancellation, and unloads on model switch or recoverable OOM/init failure. Business logic and unit tests MUST NOT depend on the native MediaPipe SDK types.

#### Scenario: Lazy load then generate
- **WHEN** a completion is requested and the selected model file exists under `filesDir/llm_models/`
- **THEN** the engine loads the model if needed and returns generated text (or a structured failure) without blocking the UI thread

#### Scenario: Unload on model change
- **WHEN** the active model id changes while another model is loaded
- **THEN** the previous native session is closed before the new model is loaded

### Requirement: MediaPipe GenAI runtime
The app SHALL use Google MediaPipe Tasks GenAI (`com.google.mediapipe:tasks-genai` from Google Maven) as the default on-device runtime, compatible with arm64-v8a and 16 KB page alignment, without requiring custom CMake/NDK builds in CI.

#### Scenario: Dependency resolves
- **WHEN** the project is assembled with network access to Google Maven
- **THEN** `tasks-genai` resolves and `assembleDebug` succeeds

### Requirement: On-device tool calling via prompt + parser
Because on-device models lack OpenAI function-calling APIs, the system SHALL inject a compact tool catalog and require responses in `<tool_call>{"name":"...","arguments":{...}}</tool_call>` form, and SHALL parse those into standard `ToolCall` objects for `AgentOrchestrator`.

#### Scenario: Valid tool_call tag
- **WHEN** the model returns `<tool_call>{"name":"open_app","arguments":{"app_name":"Telegram"}}</tool_call>`
- **THEN** the parser yields a `ToolCall` with name `open_app` and JSON arguments

#### Scenario: Plain text without tools
- **WHEN** the model returns ordinary assistant text with no tool markers
- **THEN** the result has empty `toolCalls` and preserves the text content

#### Scenario: Malformed JSON inside tool_call
- **WHEN** a `<tool_call>` block contains invalid JSON
- **THEN** the parser skips that block and does not crash; remaining valid calls (if any) are returned

### Requirement: LLM execution modes
The system SHALL support `LlmExecutionMode` values `CLOUD_ONLY`, `LOCAL_ONLY`, and `HYBRID_FALLBACK` persisted in settings.

#### Scenario: Cloud only
- **WHEN** mode is `CLOUD_ONLY`
- **THEN** completions use only the configured cloud provider and do not call the on-device engine

#### Scenario: Local only
- **WHEN** mode is `LOCAL_ONLY` and an active downloaded model is selected
- **THEN** completions use only the on-device engine (no cloud network call)

#### Scenario: Hybrid fallback
- **WHEN** mode is `HYBRID_FALLBACK` and the cloud provider fails with a network error or the device is offline
- **THEN** the request is retried on the on-device engine

#### Scenario: Missing local model
- **WHEN** mode is `LOCAL_ONLY` or hybrid fallback needs the local engine, but no model is downloaded/selected
- **THEN** the system returns a localized RU/EN error that tells the user to download or import a model in Settings → On-device LLM, and MUST NOT answer with the old `local-stub` placeholder success/fake reply

### Requirement: On-device model manager
The system SHALL store models under `filesDir/llm_models/`, expose a recommended catalog with public download URLs and sizes, support cancelable downloads with progress and atomic `.part` rename, free-space checks, active model selection, deletion with confirmation, and import of compatible `.task`/`.bin` files via the system document picker.

#### Scenario: Atomic download
- **WHEN** a catalog download completes successfully
- **THEN** the final file exists without a `.part` suffix and incomplete `.part` files are not treated as ready models

#### Scenario: Import local file
- **WHEN** the user picks a compatible model file via `OpenDocument`
- **THEN** the file is copied into `filesDir/llm_models/` and becomes selectable as the active model

### Requirement: Local generation parameters
The system SHALL persist safe defaults for on-device `maxTokens` and `temperature` and apply them when creating the MediaPipe session.

#### Scenario: Defaults applied
- **WHEN** the user has not overridden local parameters
- **THEN** generation uses documented safe defaults (bounded temperature and max tokens)

### Requirement: Diagnostics for on-device LLM
Diagnostic dumps SHALL include execution mode, engine id, active model id/name, downloaded model count, and last error or latency, without API keys or download tokens.

#### Scenario: Dump without secrets
- **WHEN** the user exports diagnostics
- **THEN** the report contains on-device LLM status fields and does not include Hugging Face or cloud API secrets
