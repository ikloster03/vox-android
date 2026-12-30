## ADDED Requirements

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
