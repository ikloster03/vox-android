# Tasks: add-on-device-llm

## 1. Core contracts (`:core-llm`)

- [x] 1.1 Add `LlmExecutionMode` (`CLOUD_ONLY` / `LOCAL_ONLY` / `HYBRID_FALLBACK`) to `LlmConfig` with migration from `kind`/`offlineFallbackEnabled`
- [x] 1.2 Define `OnDeviceLlmEngine` (load / generate / cancel / unload / readiness) isolated from native SDK
- [x] 1.3 Implement `OnDeviceToolCallParser` + compact on-device system prompt builder for tools
- [x] 1.4 Implement `OnDeviceLlmProvider` (`LocalLlmProvider`) using engine + parser; replace stub usage in factory
- [x] 1.5 Extend routing for three execution modes (keep `FallbackLlmRouter` semantics for hybrid)

## 2. Model store & MediaPipe (`:app`)

- [x] 2.1 `OnDeviceModelStore` under `filesDir/llm_models/` (catalog, download `.part`→final, free space, cancel, delete, import via URI)
- [x] 2.2 Recommended catalog entries (MediaPipe `.task`/`.bin`, sizes, RU/EN notes, public URLs)
- [x] 2.3 `MediaPipeOnDeviceLlmEngine` wrapping `tasks-genai` with GPU→CPU fallback, OOM guards
- [x] 2.4 Wire `LlmFactory` / `SecureSettingsStore` for execution mode + local params (`maxTokens`, `temperature`, HF token optional)

## 3. Settings UI & diagnostics

- [x] 3.1 Settings hub + nav route «Локальная LLM» / «On-device LLM»
- [x] 3.2 Screen: mode switcher, engine/model status, catalog, download progress, select, delete confirm, import FAB, params
- [x] 3.3 Localized missing-model errors (RU/EN) pointing to Settings → On-device LLM
- [x] 3.4 Diagnostic dump fields (mode, engine, active model, downloaded count, last error/latency) without secrets
- [x] 3.5 EN/RU string parity for all new resources

## 4. Tests & verification

- [x] 4.1 Unit tests: store (catalog/import/select/delete/`.part`), parser, routing modes (incl. no model)
- [x] 4.2 `StringsParityTest` green; navigation/E2E hub destination count updated
- [x] 4.3 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 4.4 `./gradlew releaseE2eSmokeTest` ×2
- [x] 4.5 `openspec validate --strict` for this change
