## 1. OpenSpec

- [x] 1.1 Proposal + delta specs (`accessibility-snapshot`, `agent-tools`, `action-memory`)
- [x] 1.2 `openspec validate --strict`

## 2. Row context in read_screen

- [x] 2.1 Add optional `"row"` on distilled interactive list controls (Switch/CheckBox/generic labels)
- [x] 2.2 Unit test: alarm list switches at 11:30 vs 16:30 each get distinct `row`
- [x] 2.3 Update RU/EN system prompts: match `row` + bounds; re-read after toggle

## 3. Scroll without node

- [x] 3.1 Auto-pick largest visible `scrollable=true` when `node` omitted for scroll / scroll_up / scroll_down
- [x] 3.2 Mirror in CommandTestScreen; unit test for resolver

## 4. Clean final reply / ChatMemory

- [x] 4.1 Detect technical tool noise and step-TTS dumps in fallback + `sanitizeForChat`
- [x] 4.2 Unit tests: no `error: node required` / raw step glue in fallback or stored assistant text

## 5. ActionMemory time slots

- [x] 5.1 Reject digits/times/durations as `{recipient}`; extract `{time}` for `HH:MM`
- [x] 5.2 Unit test: `поставь будильник на 16:30` → intent key with `{time}`, not `{recipient}:30`

## 6. Verification

- [x] 6.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 6.2 `./gradlew releaseE2eSmokeTest` ×2
