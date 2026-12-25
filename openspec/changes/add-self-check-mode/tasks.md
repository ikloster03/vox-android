# Tasks: add-self-check-mode

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas (`self-check`, `diagnostics`, `app-navigation`, `compact-list-ui`, `i18n`)
- [x] `openspec validate add-self-check-mode --strict`

## 2. Redactor + report (core-debug)
- [x] `SelfCheckRedactor` — phones, emails, URLs (query/path), IPs, tokens/API keys, quoted personal text, memory/chat content lines
- [x] `SelfCheckReportFormatter` — header, per-check table, summary, redacted log/crash tail
- [x] Unit tests: zero PII/secrets leakage; technical tags/packages/stack traces preserved

## 3. Runner (app)
- [x] Models: `SelfCheckStatus` PENDING/RUNNING/PASS/WARN/FAIL/SKIP + duration + note
- [x] `SelfCheckRunner` suite: permissions, overlay probe, tasks/notes CRUD cleanup, plan/time, memory counts, TTS/STT, LLM config, safe nav+read_screen
- [x] Cancellation; `finally` always deletes synthetic records and hides overlay
- [x] Runner unit tests with mocked deps

## 4. UI + Settings + share
- [x] Settings hub row «Режим проверки» next to App Explorer
- [x] Self-Check screen: Run / Stop, live compact rows, summary, Share report
- [x] FileProvider `shared_self_check/` + share helper; RU/EN i18n + TalkBack
- [x] Nav route + nested settings wiring + navigation unit test

## 5. Verification
- [x] `openspec validate add-self-check-mode --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
