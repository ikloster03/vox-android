# Tasks: fix-zero-tool-device-action-hallucination

## 1. OpenSpec
- [x] 1.1 proposal.md / tasks.md / delta specs
- [x] 1.2 `openspec validate --strict`

## 2. Zero-tool completion guard
- [x] 2.1 Expand device-action request markers (cancel/toggle/volume/media/calendar/contacts RU+EN)
- [x] 2.2 Detect completion/status claims (отключён / disabled / «в списке он теперь» / …)
- [x] 2.3 Orchestrator: retry with strict reminder + `tool_choice=required` (400→auto fallback)
- [x] 2.4 Fail closed with localized error; strip fabricated reply from history (no ChatMemoryStore poison)
- [x] 2.5 Keep Q&A / clarifying questions without claims unblocked

## 3. Diagnostics
- [x] 3.1 Deduplicate consecutive identical A11y snapshot logs
- [x] 3.2 Tail-first capped export in DiagnosticReport / VoxDebugLog

## 4. Tests & verification
- [x] 4.1 Unit tests: cancel-alarm completion claim → retry+fail-closed; Q&A/clarify OK; snapshot dedup; export tail
- [x] 4.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 4.3 `./gradlew releaseE2eSmokeTest` ×2
