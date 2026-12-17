# Changelog

Все заметные изменения проекта Vox документируются в этом файле.

Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/),
проект придерживается [Semantic Versioning](https://semver.org/lang/ru/).

## [Unreleased]

### Fixed
- HTTP 422 `tools[0]: missing field 'type'`: JSON-сериализатор теперь всегда эмитит `"type":"function"` для tools (`encodeDefaults = true` + `@EncodeDefault`).
- Цифровой помощник не сбрасывается в «Нет» на Android 12–15 / HyperOS: добавлены обязательный `recognitionService` и `VoxRecognitionService`.

### Added
- Вкладка «Модели»: каталог STT/LLM, загрузка через OkHttp с прогрессом, Wi‑Fi guard, выбор активной модели и локальное хранение в `filesDir/models/`.
- Отдельный translucent overlay ассистента (`AssistantOverlayActivity` / `Theme.Vox.AssistantOverlay`) для Digital Assistant / ACTION_ASSIST вместо главного экрана настроек.
- Кнопка «Открыть экран ассистента» на вкладке «Тест».
- Кнопка «Проверить соединение» на экране LLM (ping `/chat/completions`, latency / HTTP-ошибки).
- Подсказка Restricted Settings и кнопка «Открыть „О приложении“» в секции спецвозможностей на Setup.
- Стартовый multi-module Kotlin + Jetpack Compose проект голосового ассистента доступности (minSdk 31, targetSdk 35, arm64-v8a).
- Модули `:app`, `:core-llm`, `:core-agent`, `:core-audio-stt`, `:feature-voice-assistant`, `:feature-a11y`.
- OpenAI-compatible LLM-клиент (DeepSeek / custom), локальный stub и `FallbackLlmRouter`.
- Агент с инструментами `open_app`, `send_telegram_message`, `ui_action`, `read_screen` и `ConfirmationGuard` («да» / «отмена»).
- Интеграция Digital Assistant (`VoiceInteractionService`) и TalkBack-safe Accessibility Service.
- Экран настройки (ассистент, a11y, микрофон, HyperOS/MIUI), настройки LLM и тест команд.
- CI: workflow **Build APK** (тесты + артефакты) и **Release APK** (changelog + GitHub Release).
