# Tasks — Stable Plan mutation targets

## 1. Contract

- [x] 1.1 Capture the case where «купить» matches two tasks. Verify that Vox offers distinguishable options and leaves both tasks untouched.
- [x] 1.2 Cover the case where a confirmed task disappears and another task inherits its title. Verify that the replacement is untouched and the user is told to select again.

## 2. Implementation

- [x] 2.1 Separate read-only fuzzy search from mutation resolution.
- [x] 2.2 Resolve ID or unique title before prompting and carry the selected ID and displayed summary through execution.

## 3. Acceptance

- [x] 3.1 Test duplicate titles, partial details, exact IDs, stale confirmation and active-run deletion through voice and UI.
- [x] 3.3 Keep the pending Plan choice in the live session, exclude the current command row, cap spoken options, and cover the real session path with a history-only fake LLM.
- [x] 3.4 Chosen resume continues ReAct; chosen edit failures use typed result/ledger; clarification context survives prompt refresh; title match before unrelated; whole-phrase clarification cancel; `list_plan_tasks` kind/count logs.
- [x] 3.5 Strict ordered free-text match (exact title → whole-word → status); no ledger clear on choice; chosen edit continues ReAct; compound + prior-failure session coverage.
- [x] 3.6 Verb-form map for pending Plan choices; exact title before negation; chosen edit judged by exact action key; session path asserts no `call_contact` / honest same-tool ledger.
- [x] 3.7 Reject missing UUID fallback, constrain model choices to displayed targets, preserve edit payloads and distinguish deletion prompts.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice; device checks remain manual.
      - [x] 3.2a lintDebug / testDebugUnitTest / assembleDebug (local — re-run on final head)
      - [x] 3.2b releaseE2eSmokeTest ×2 on final head (local)
      - [ ] 3.2c Device checks on Xiaomi 17 / HyperOS / TalkBack (manual — leave unticked)
