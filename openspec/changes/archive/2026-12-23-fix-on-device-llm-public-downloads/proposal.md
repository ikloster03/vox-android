# Change: Fix on-device LLM downloads (public catalog + HF auth)

## Why

Vox 0.17.3 recommended on-device models all point at **gated** Hugging Face Gemma repos (`litert-community/Gemma*`). Anonymous downloads return `HTTP 401`, so users cannot install local models out of the box. Verified public MediaPipe `.task` models (Qwen 2.5, Phi-4 Mini) return `HTTP 302` → CDN without a token and have stronger Russian support.

## What Changes

- Replace the default recommended catalog with three verified **non-gated** `litert-community` MediaPipe `.task` URLs (Qwen 2.5 1.5B / 0.5B, Phi-4 Mini), with accurate byte sizes and EN/RU descriptions.
- Keep previously downloaded model directories / custom imports selectable via `OnDeviceModelStore` even when catalog IDs change.
- Store an optional Hugging Face token in `EncryptedSharedPreferences` (never logged or dumped in diagnostics).
- Attach `Authorization: Bearer` **only** for `huggingface.co` requests; rely on OkHttp stripping the header on cross-host 302 CDN redirects.
- Map HTTP 401/403 to clear localized RU/EN messages instead of bare `HTTP 401`.
- Cap `maxTokens` / MediaPipe session options to each model’s KV-cache / context limit (e.g. 1280 vs 4096) so smaller models do not crash when the user configures a higher global max.
- Support downloading a gated/custom `.task` URL via the on-device “+” custom-URL flow using the optional token.

## Impact

- Affected capability: `on-device-llm` (settings catalog, downloader, MediaPipe load options, diagnostics secrets).
- User-visible: recommended models change; downloads work without a token; clearer gated-model errors; safer HF token storage.
- Compatibility: old Gemma files already on disk remain importable/selectable by directory id; new catalog IDs are used for new downloads.
