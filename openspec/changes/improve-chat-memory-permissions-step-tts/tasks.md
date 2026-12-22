## 1. OpenSpec

- [x] 1.1 Draft proposal, tasks, delta specs
- [x] 1.2 `openspec validate --strict`

## 2. Chat spacing and composer gap

- [x] 2.1 Extract spacing constants (in-group ~8.dp, between-group ~14.dp, list bottom ~16.dp)
- [x] 2.2 Apply in `ChatScreen` LazyColumn + composer gap; keep IME / bottom-bar contract
- [x] 2.3 Unit-test spacing constants

## 3. Memory tab and page

- [x] 3.1 Add `MEMORY` to `VoxNavigation` / `VoxBottomTabs` (4 tabs)
- [x] 3.2 Create `MemoryScreen` (add / list / delete-with-confirm / empty / bottom clearance)
- [x] 3.3 Remove chat Memory dropdown; move clear-chat to header with confirm
- [x] 3.4 Wire NavHost + strings + TalkBack semantics
- [x] 3.5 Update navigation / Release E2E tab assertions

## 4. Permissions screen

- [x] 4.1 Per-permission cards with status pills (connected / required)
- [x] 4.2 Summary «N of M» + TalkBack coexistence note
- [x] 4.3 Accent vs tonal action buttons; HyperOS hint only in a11y card
- [x] 4.4 `navigationBarsPadding` / bottom clearance
- [x] 4.5 Unit-test status labeling / summary helpers

## 5. ICU-safe regex

- [x] 5.1 Fix `UserFacingSpeechSanitizer` patterns (escape `}` / `]`)
- [x] 5.2 Audit and fix other risky `Regex` / `Pattern.compile` in repo
- [x] 5.3 Regression test: sanitizer loads + patterns have no bare literal `}`/`]`

## 6. Step narration TTS

- [x] 6.1 Fix `speakStepPhrase`: sanitize safely, retry when TTS not ready, log speak/skip
- [x] 6.2 Explicitly ignore `UTTERANCE_STEP` in `markSpeakDone` (no STT restart)
- [x] 6.3 Ensure tool steps narrate on Chat / Voice / Test paths
- [x] 6.4 Unit-tests: tracker → speakStep with human phrases; TTS dispatch policy

## 7. Plan persist on interrupt

- [x] 7.1 Persist IN_PROGRESS on beginUserTask; PAUSED on pause/fail/cancel/CancellationException
- [x] 7.2 Do not swallow new tasks when tracker stuck PAUSED; ignore systemui false auto-pause
- [x] 7.3 Unit-tests for Plan persist + systemui policy

## 8. Verify

- [x] 8.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 8.2 `./gradlew releaseE2eSmokeTest` ×2
- [ ] 8.3 Open PR to `main` (do not merge)
