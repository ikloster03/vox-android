# Tasks: fix-telegram-click-tts-confirm

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas для `telegram-automation`, `agent-tools`, `stt-tts`, `voice-overlay`

## 2. Click rematch + gesture fallback
- [x] `findMatching`: сравнивать через `spokenText()`, fallback по bounds
- [x] `performSemanticClick` / `clickWithFallbacks`: при `ACTION_CLICK=false` всегда gesture tap по центру bounds; лог `ACTION_CLICK=false → gesture tap`
- [x] `performGestureTapAt` / click по координатам из DistilledNode bounds, если rematch не нашёл узел
- [x] Unit-тесты rematch / click policy

## 3. TelegramAdapter Send retry
- [x] После клика Send (~350–500 мс) проверить очистку EditText; при остатке текста — 1 прямой gesture tap по центру кнопки и перепроверка
- [x] Unit-тесты политики retry

## 4. TTS / user-facing sanitization
- [x] Чистый `UserFacingSpeechSanitizer`: срезать `Контекст экрана:`, `pkg=`, `узлы=[`, `recovery=[`, JSON-дампы узлов
- [x] Применять в `AgentSessionController.emitSpeak` (и в overlay responseText)
- [x] Системный промпт: не озвучивать узлы без явной просьбы прочитать экран
- [x] Unit-тесты sanitizer

## 5. Confirmation policy
- [x] `send_telegram_message` → SAFE; описание/промпт: явный Telegram → сразу; без канала → уточнить; delete → confirm
- [x] `forget_fact` → SENSITIVE
- [x] Обновить E2E / unit-тесты подтверждений

## 6. STT bonus
- [x] Исключить `ai.x.grok.bot`, `com.anthropic.claude` из auto rank
- [x] Тест селектора

## 7. Verification
- [x] `openspec validate fix-telegram-click-tts-confirm --strict` OK
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
