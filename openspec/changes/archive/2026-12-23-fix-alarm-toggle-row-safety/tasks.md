# Tasks: fix-alarm-toggle-row-safety

## 1. OpenSpec
- [x] 1.1 Draft proposal + delta specs (`accessibility-snapshot`, `action-memory`, `agent-tools`)
- [x] 1.2 `openspec validate --strict`

## 2. Screen snapshot / click rematch
- [x] 2.1 Container-based `row` for list items; Y-band fallback; MIUI toggle classes + duplicated labels; `checked` preserved
- [x] 2.2 Bounds-aware rematch for click-by-id (never first duplicate label); log `row` on click
- [x] 2.3 Unit tests: MIUI SlidingButton / checkable alarm rows `12:00` vs `16:30`; click-by-id does not hit wrong row

## 3. ActionMemory
- [x] 3.1 Record `rowContext` (+ slot placeholders) on list/toggle clicks
- [x] 3.2 Replay aborts before click when ambiguous without unique `rowContext`
- [x] 3.3 Skip heal/`ok++` after unsafe LLM recovery (`navigate_back` / ambiguous clicks)
- [x] 3.4 Load-time migration: invalidate `{recipient}:digits` and legacy unsafe toggle recipes
- [x] 3.5 Unit tests for replay abort/success and migration

## 4. Prompts
- [x] 4.1 Strengthen RU/EN list-toggle + destructive-sheet rules

## 5. Verification
- [x] 5.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.2 `./gradlew releaseE2eSmokeTest` ×2
