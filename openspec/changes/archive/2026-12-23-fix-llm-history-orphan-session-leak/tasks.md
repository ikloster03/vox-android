## 1. OpenSpec

- [x] 1.1 Proposal + delta specs under `agent-tools`
- [x] 1.2 `openspec validate --strict` for this change

## 2. LLM history sanitize (read path)

- [x] 2.1 Pure sanitize helper: drop orphaned `user` turns without a following `assistant`
- [x] 2.2 Session recency: exclude turns when gap to now or between consecutive turns > 15 minutes
- [x] 2.3 Wire into `ChatMemoryStore.recentMessagesForLlm` (keep UI history untouched)
- [x] 2.4 Unit tests: orphan strip, multi-orphan, stale session, fresh multi-turn

## 3. Cancel / abort write path

- [x] 3.1 On `CancellationException` / recipe abort, record a short assistant cancelled marker
- [x] 3.2 Unit / behavior coverage that cancelled turn does not poison the next seed

## 4. System prompt

- [x] 4.1 Add RU + EN rule: execute only the latest user message; never re-run old actions from history
- [x] 4.2 Assert prompt contains the rule in unit / release-e2e smoke checks as needed

## 5. Verification

- [x] 5.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.2 `./gradlew releaseE2eSmokeTest` ×2
