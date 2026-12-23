# Tasks: fix-on-device-llm-public-downloads

## 1. Spec & catalog

- [x] 1.1 OpenSpec proposal + delta requirements; `openspec validate --strict`
- [x] 1.2 Replace recommended catalog with public Qwen 2.5 / Phi-4 Mini `.task` URLs, accurate `sizeBytes`, context limits, `needsHuggingFaceToken=false`
- [x] 1.3 EN/RU string updates (HF token hint, 401/403 messages, custom URL download)

## 2. Downloader & secrets

- [x] 2.1 Move HF token to EncryptedSharedPreferences; never log or include in diagnostics
- [x] 2.2 Attach `Authorization: Bearer` only for `huggingface.co` hosts; blank token → no header
- [x] 2.3 Localized HTTP 401/403 download errors; follow 302 with progress from final CDN `Content-Length`
- [x] 2.4 “+” custom URL download flow for gated/custom `.task` files

## 3. Prompt / context compatibility

- [x] 3.1 Catalog / filename-derived context limits (1280 / 4096); clamp `OnDeviceGenerateOptions.maxTokens` accordingly in engine load path
- [x] 3.2 Keep `<tool_call>` prompt/parser compatible with Qwen 2.5 / Phi-4 via MediaPipe

## 4. Tests & verification

- [x] 4.1 Unit tests: public catalog URLs/sizes/IDs; MockWebServer 302 + auth host scoping; 401/403 messages; context clamp
- [x] 4.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 4.3 `./gradlew releaseE2eSmokeTest` ×2
