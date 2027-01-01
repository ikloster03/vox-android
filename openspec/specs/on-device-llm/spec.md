# on-device-llm Specification

## Purpose

On-device MediaPipe LLM catalog, download/auth, and local inference tool-calling.

## Requirements

### Requirement: Public recommended on-device catalog
The system SHALL expose a recommended MediaPipe `.task` catalog whose default entries use public (non-gated) Hugging Face `litert-community` download URLs with accurate byte sizes so anonymous downloads succeed without authentication. Recommended entries MUST set `needsHuggingFaceToken=false` and MUST NOT default to gated Gemma license repos.

#### Scenario: Public recommended catalog downloads anonymously
- **WHEN** the user downloads a recommended catalog model with no Hugging Face token configured
- **THEN** the HTTP client follows Hugging Face `302` redirects to the CDN and stores the `.task` file without requiring authentication

#### Scenario: Catalog metadata is accurate
- **WHEN** the recommended catalog is listed in Settings → On-device LLM
- **THEN** each entry has a stable id, MediaPipe-compatible file name, public `https://huggingface.co/litert-community/...` URL, positive `sizeBytes`, EN and RU descriptions, and `needsHuggingFaceToken=false`

### Requirement: Legacy and custom on-device models remain selectable
The system SHALL keep models previously downloaded under older catalog ids (or custom imports) selectable when their files still exist under `filesDir/llm_models/`, and SHALL support downloading a user-supplied custom HTTPS `.task`/`.bin` URL via the on-device “+” flow.

#### Scenario: Legacy downloaded model still selectable
- **WHEN** a model directory under `filesDir/llm_models/` contains a ready `.task`/`.bin` file whose id is no longer in the recommended catalog
- **THEN** the model still appears as an imported/downloaded model and can be selected as active

#### Scenario: Custom URL download
- **WHEN** the user submits a custom HTTPS URL to a MediaPipe `.task`/`.bin` via the on-device “+” flow
- **THEN** the file is downloaded into `filesDir/llm_models/` with progress and becomes selectable

### Requirement: Optional Hugging Face token storage
The system SHALL offer an optional Hugging Face access token setting on the On-device LLM screen, stored in `EncryptedSharedPreferences` (Android Keystore). The token MUST be omitted from logs and diagnostic dumps.

#### Scenario: Token stored encrypted and not dumped
- **WHEN** the user saves a Hugging Face token and later exports diagnostics
- **THEN** the token value does not appear in the diagnostic text or debug log lines for the download

### Requirement: Hugging Face Authorization scoping
When the Hugging Face token is non-blank, download requests to `huggingface.co` SHALL include `Authorization: Bearer <token>`. Requests to other hosts, including CDN hosts after cross-host `302` redirects, MUST NOT carry that Authorization header. When the token is blank, no Authorization header is sent.

#### Scenario: Bearer only on huggingface.co
- **WHEN** a download URL host is `huggingface.co` and a non-blank token is configured
- **THEN** the initial request includes `Authorization: Bearer <token>`, and after a cross-host `302` to a CDN host the follow-up request has no Authorization header

#### Scenario: Blank token skips Authorization
- **WHEN** the Hugging Face token setting is blank
- **THEN** download requests omit the Authorization header

### Requirement: Localized gated download errors
HTTP `401` and `403` download failures SHALL surface a clear localized RU/EN message explaining that a Hugging Face token and accepted model license are required, including the status code.

#### Scenario: Localized gated failure
- **WHEN** a model download receives HTTP 401 or 403
- **THEN** the user-visible error is a localized RU or EN sentence that mentions the need for a Hugging Face token and accepted model license and includes the HTTP status code (not only `HTTP 401`)

### Requirement: Clamp generation to model context window
When the active on-device model declares a smaller context / KV-cache limit than the configured global `localMaxTokens` (for example 1280 vs 4096), the engine MUST clamp `maxTokens` to that model limit so MediaPipe load or generation does not fail solely because of the mismatch.

#### Scenario: Clamp to model context window
- **WHEN** the configured `localMaxTokens` exceeds the active model’s context limit (e.g. 4096 configured, model `ekv1280`)
- **THEN** MediaPipe `setMaxTokens` uses a value ≤ the model context limit and does not crash solely due to the mismatch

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

### Requirement: Self-Check may smoke-test a downloaded on-device model
Self-Check SHALL be allowed to call `OnDeviceLlmEngine.ensureLoaded` / `generate` for a short deterministic prompt against a downloaded model file, with cancellation on timeout, without requiring cloud credentials. Production inference contracts (background dispatcher, unload/OOM recovery) remain unchanged for normal chat use.

#### Scenario: Timed smoke does not require API key
- **WHEN** a local `.task` model is downloaded and cloud API key is blank
- **THEN** Self-Check can still attempt on-device smoke inference and report PASS/FAIL/SKIP independently of the cloud LLM stack check
