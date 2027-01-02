# Tasks: add-settled-navigation-selectors-wait

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas for `agent-tools` and `accessibility-snapshot`
- [x] `openspec validate add-settled-navigation-selectors-wait --strict`

## 2. Pure helpers (`feature-a11y`)
- [x] `UiNodeSelector` model + matcher (text / text_contains / content_desc / resource_id / class_name / clickable_only / index)
- [x] `ScreenSettlePolicy` + `ScreenSettleWaiter` (`normal` / `fast` / `none`, abort on pause/cancel)
- [x] Window/app change detection via screen signatures
- [x] `WaitForPolicy` polling helper
- [x] `ScrollUntilTextPolicy` step-by-step scroll helper
- [x] Delivery `outcome` helper (`sent` / `not_sent` / `unknown`)

## 3. Agent tools + wiring
- [x] Extend `ui_action` schema: `selector` (nested or flat), `settle`, `scroll_until_text` / `scroll_until`, `max_scrolls`
- [x] Add SAFE `wait_for` tool (timeout clamped 500..10000, default 5000)
- [x] Wire settle + verdict + embedded `screen` into `ui_action` / `open_app` / `open_url` in `AssistRuntime`
- [x] Wire `wait_for` and selector-based targeting / scroll-until
- [x] Do NOT modify `ActionHighlightOverlay.kt`

## 4. Compaction + prompts + stall
- [x] `ScreenHistoryCompactor` compacts embedded `screen` in older `ui_action` / `wait_for` / `open_app` / `open_url` results
- [x] Orchestrator calls compaction after those tools too
- [x] Update RU & EN system prompts (prefer settled screen / `wait_for` / selectors)
- [x] Keep `StallDetector`, `ConfirmationGuard`, `AppNavigationRecovery` compatible (`wait_for` stall-exempt)

## 5. Unit tests
- [x] `UiNodeSelector` matching cases
- [x] `ScreenSettleWaiter` bounds / abort / change flags
- [x] `wait_for` immediate / delayed / package / timeout / pause
- [x] `scroll_until_text` first screen / after N scrolls / end-of-list / pause
- [x] Stale compaction for embedded screens

## 6. Verification
- [x] `openspec validate add-settled-navigation-selectors-wait --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
