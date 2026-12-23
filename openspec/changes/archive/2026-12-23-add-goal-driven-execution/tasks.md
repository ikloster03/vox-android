# Tasks: add-goal-driven-execution (PR #1)

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `agent-tools`
- [x] `openspec validate add-goal-driven-execution --strict`

## 2. Progress + stale screen compaction
- [x] `TaskProgressTracker` + `update_progress` tool; inject concise progress into system prompt
- [x] Compact earlier `read_screen` tool results to 1-line stale placeholders; keep only latest full
- [x] Unit tests for compaction + progress prompt block

## 3. Step budget + continuation
- [x] Default `DEFAULT_MAX_REACT_STEPS = 100` (constructor-injectable)
- [x] On exhaustion: no ActionMemory ok, no Plan COMPLETED; ask RU/EN continue +100; persist resumable state
- [x] Affirmation («да» / «continue» / …) extends budget by +100 and resumes; decline / new request clears state
- [x] Unit tests with small injected `maxSteps`

## 4. StallDetector + honest finalization
- [x] `StallDetector` (3 identical calls OR 4 no-change `ui_action`)
- [x] Early stop; no ActionMemory; honest goal-not-completed + stuck step + likely cause
- [x] Unit tests

## 5. compose_email
- [x] Tool + `EmailComposer` (`ACTION_SENDTO` mailto, EXTRA_*, MAIL default package)
- [x] RU/EN prompt: prefer `compose_email`; screen-first follow-ups without re-open_app
- [x] Unit tests for intent construction / package targeting

## 6. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
