## 1. OpenSpec and theme

- [x] 1.1 Draft proposal, delta specs (`chat-ui`, `app-navigation`), tasks; `openspec validate --strict`
- [x] 1.2 Ensure forest `surfaceContainer` / `surfaceContainerHigh` tokens support elevated cards and bubbles without Telegram blues

## 2. Chat screen

- [x] 2.1 Pure timeline helpers: date labels, time format, sender grouping from `ChatTurn.timestamp` / `role` (unit-tested)
- [x] 2.2 Floating capsule header (Vox title + live status; Memory as existing action only)
- [x] 2.3 Message bubbles: user = primary accent right, assistant = elevated surface left; tail corners; in-bubble time; group spacing
- [x] 2.4 Centered date pills; compact status / system pills
- [x] 2.5 Capsule composer («Сообщение», multi-line) + 48.dp circular mic/send; preserve STT auto-send and busy gates
- [x] 2.6 Keep MainActivity IME contract: `imePadding`, hide floating pill while IME open, content gap when closed

## 3. Settings screens

- [x] 3.1 Settings hub: clean title, grouped rounded cards, icon badges, title+subtitle rows, indented dividers, bottom clearance
- [x] 3.2 Shared settings chrome helpers for nested screens
- [x] 3.3 Permissions / Models / LLM / Test: same card language + Back header; no logic regressions

## 4. TalkBack and tests

- [x] 4.1 Semantics: bubbles (sender/text/time), header, input, mic/send, settings rows (merged title+subtitle), ≥48.dp targets
- [x] 4.2 Unit tests for timeline grouping/date/time and settings chrome constants
- [x] 4.3 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 4.4 `./gradlew releaseE2eSmokeTest` twice
