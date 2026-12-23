# Tasks: fix-xiaomi-overlay-a11y-tts

## 1. OpenSpec deltas
- [x] proposal.md / tasks.md / capability deltas

## 2. Time + weather guards
- [x] Prompt: всегда `get_current_time` / `get_weather`; не доверять времени из истории
- [x] `CallActionHeuristics` weather/time request + missing-tool claims + reminders
- [x] Orchestrator corrective retry + unit / E2E tests

## 3. A11y windows under overlay
- [x] `AccessibilityWindowPicker` (layer + type, skip own/empty)
- [x] `VoxAccessibilityService` logging `pkg` / `windows`; public distilled nodes API
- [x] `ScreenDistiller`: hintText / stateDescription / paneTitle
- [x] Unit tests for picker + distiller relevance

## 4. Telegram under overlay
- [x] `TelegramAdapter.liveNodes` via preferred root / distilled API
- [x] Settle delay after list chat tap before composer lookup

## 5. TTS barge-in + fallback
- [x] `stopSpeaking` cancels fallback; ignores done for interrupted utterance
- [x] Overlay remount / dismiss barge-in stops TTS; `onStop` keeps TTS for `open_app`
- [x] Single listen job; short post-stop pause
- [x] Dynamic fallback timeout + `isSpeaking` guard; update policy tests

## 6. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
