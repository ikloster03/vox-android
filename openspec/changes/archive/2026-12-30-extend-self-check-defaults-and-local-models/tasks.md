# Tasks: extend-self-check-defaults-and-local-models

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas (`self-check`, `diagnostics`, `default-apps`, `on-device-llm`, `stt-tts`, `i18n`, `compact-list-ui`)
- [x] `openspec validate extend-self-check-defaults-and-local-models --strict`

## 2. Default apps preflight + check
- [x] `SelfCheckDefaultAppsPolicy` — assigned/missing/uninstalled slugs, PASS/WARN (PII-free)
- [x] `SelfCheckDeps.probeDefaultApps()` + Android wiring via `DefaultAppsStore` + installed packages
- [x] Suite step `default_apps` early in catalog
- [x] Self-Check UI preflight banner + «Configure default apps» navigation
- [x] Unit tests: all assigned → PASS / banner hidden; missing/uninstalled → WARN + exact slugs

## 3. On-device LLM smoke
- [x] `SelfCheckOnDeviceLlmPolicy` — SKIP / PASS / FAIL from smoke outcome
- [x] `probeOnDeviceLlmSmoke()` — file check + timed generate on background; cancel in `finally`; no raw text in notes
- [x] Suite step `on_device_llm`
- [x] Unit tests: not downloaded SKIP; success PASS; throw/timeout/empty FAIL without crashing runner

## 4. Local STT readiness
- [x] `SelfCheckLocalSttPolicy` — SKIP / PASS / WARN / FAIL; mic must stay closed
- [x] `probeLocalStt()` — file validation + init/readiness without `startListening`; release in `finally`
- [x] Suite step `local_stt` (Voice system STT resolution unchanged)
- [x] Unit tests: not downloaded SKIP; init ok PASS + released; corrupt FAIL

## 5. Redaction + i18n + UI
- [x] Confirm new notes/report lines leak zero PII/secrets (redactor tests)
- [x] RU/EN strings + TalkBack for preflight / new row titles

## 6. Verification
- [x] `openspec validate extend-self-check-defaults-and-local-models --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
