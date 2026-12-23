# Tasks: extend-memory-facts-actions

## 1. OpenSpec

- [x] 1.1 Draft proposal, delta specs, tasks
- [x] 1.2 Validate with `openspec validate extend-memory-facts-actions --strict`

## 2. Fact model + ChatMemoryStore

- [x] 2.1 Add `MemoryFactCategory`, `MemoryFactSource`, extend `MemoryFact` with defaults
- [x] 2.2 Update `addFact` / `editFact` / `updateFactById` / delete with category, source, `updatedAt`, text dedupe
- [x] 2.3 Cap + sort `memoryFactsForPrompt` by `updatedAt` (compact plain text)
- [x] 2.4 Unit tests: legacy JSON load, CRUD metadata, prompt ordering/limit

## 3. AutoFactExtractor

- [x] 3.1 Implement extractor (system prompt rules, JSON ops parse, apply to store)
- [x] 3.2 Wire after completed turn in `AgentSessionController` / host (IO + SupervisorJob)
- [x] 3.3 Skip `local-stub`, blank/technical turns; log via `VoxDebugLog`
- [x] 3.4 Unit tests: add/update/delete/skip, one-shot filter, bad JSON resilience, dedupe

## 4. ActionMemoryStore skeleton

- [x] 4.1 Models `ActionRecipe`, `ActionRecipeStep`, `ActionNodeSelector`
- [x] 4.2 Store with StateFlow, upsert/delete/setEnabled/rename, ReentrantLock, `action_memory.json`
- [x] 4.3 Unit tests: CRUD, persistence, enable/rename

## 5. Memory UI — Facts | Actions

- [x] 5.1 Segmented control + Facts list meta (category · source)
- [x] 5.2 Fact editor: category picker
- [x] 5.3 Actions list + empty state (no FAB); recipe detail screen (rename, auto-run switch, steps, delete)
- [x] 5.4 Navigation: hide pill on recipe route; strings + TalkBack
- [x] 5.5 Unit tests for formatting / nav helpers

## 6. Verification

- [x] 6.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 6.2 `./gradlew releaseE2eSmokeTest` ×2
- [x] 6.3 Conventional commit + PR to `main` (do not merge)
