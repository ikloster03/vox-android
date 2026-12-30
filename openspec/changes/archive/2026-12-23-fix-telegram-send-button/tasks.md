# Tasks: fix-telegram-send-button

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas для `telegram-automation` и `stt-tts`

## 2. Distiller bounds + Send finder
- [x] `ScreenDistiller`: bounds (`left`/`top`/`right`/`bottom`) на snapshot/distilled node
- [x] Чистый `TelegramSendButtonFinder` (desc/viewId + geometric fallback + diagnostics)
- [x] `TelegramAdapter`: polling после SET_TEXT, лог matched/miss, semantic click

## 3. Unit tests
- [x] Finder: «Отправить» / «Send», ожидание появления, geometric справа от EditText
- [x] Distiller сохраняет bounds для кликабельных узлов

## 4. STT bonus
- [x] `RecognitionServiceSelector`: исключить Home Assistant / явные non-STT
- [x] `SttRetryPolicy`: `ERROR_INSUFFICIENT_PERMISSIONS` → rotate, не same-service retry
- [x] Тесты селектора и политики

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
