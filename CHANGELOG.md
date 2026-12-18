# Changelog

Все заметные изменения проекта Vox документируются в этом файле.

Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/),
проект придерживается [Semantic Versioning](https://semver.org/lang/ru/).

## [Unreleased]

### Added
- OpenSpec (`openspec/`) для spec-driven разработки + корневой `AGENTS.md` / `.cursor/rules/`.
- Conventional Commits: `commitlint` + workflow **Commitlint**; release notes через `changelogen` в **Release APK**.
- CodeGraph: `codegraph.json`, `./scripts/codegraph.sh`, `.cursor/mcp.json` (индекс `.codegraph/` в `.gitignore`).
- Анти-флап Release E2E smoke (`./gradlew releaseE2eSmokeTest`) — обязательный gate перед публикацией APK.

### Changed
- CI: удалён workflow **Build APK**; проверка `assembleDebug` перенесена в **CI Checks** без загрузки APK-артефактов. Публикация APK только через **Release APK** (GitHub Releases).
- Release APK: постоянная подпись через `signingConfigs.release` и Secrets `VOX_KEYSTORE_*` (fallback на debug, если секретов нет).
- STT: приоритет RecognitionService — Google Speech Services (`com.google.android.tts`) и Google Search перед AiAi (`com.google.android.as`).
- `read_screen` / `open_app`: дольше ждём a11y-снимок после открытия приложений (в т.ч. «Погода»).

### Fixed
- Эхо TTS на экране подтверждения: STT больше не стартует по фиксированным 900 мс, пока Vox ещё говорит.
- LLM больше не должен спрашивать подтверждение текстом вместо вызова `send_telegram_message` (промпт + hallucination-guard).
- Клик по строкам поиска Telegram (`ViewGroup` без `ACTION_CLICK`) через parent/gesture fallback.
- STT `ERROR_NO_MATCH (7)` на Xiaomi / HyperOS / Android 16: после ошибки слабого матча ротация на следующий RecognitionService; в настройках «Модели» — ручной выбор сервиса (или «Авто»).
- История для LLM больше не получает суффиксы `[tools_used: …]` / `[past_action_completed …]` (причина галлюцинаций DeepSeek с `tools=[]`); теги strip'аются из legacy history, ответов и TTS.
- Hallucination-guard расширен на `open_app` / `create_note` / `send_telegram_message` / `ui_action`: при `tools=[]` и тексте вроде «Заметки открыты» — corrective retry с реальным tool call.
- STT: перед retry после `ERROR_SERVER_DISCONNECTED (11)` / `BUSY (8)` / `CLIENT (5)` всегда `cancel()` + `destroy()` + новый `SpeechRecognizer` (до 2 попыток, 300/600 мс); «Слушать снова» делает hard reset.
- Вкладка «Модели»: локальный Whisper/GigaAM нельзя активировать без native runtime; при сохранённом Whisper — безопасный fallback на Android SpeechRecognizer.
- Overlay: при открытой клавиатуре поле «Текстовая команда» и кнопка «Отправить» остаются видимыми над IME; в текстовом режиме скрыт лишний ряд «Ввести текстом», есть переключатель «Голос», `ImeAction.Send` и автофокус.
- При «Ввести текстом» / печати в оверлее и на вкладке «Чат» сразу останавливаются STT и авто-ожидание голосового подтверждения.
- Подтверждение действий показывается и озвучивается человекочитаемой русской фразой без JSON и имён функций (`ToolCallFormatter`).
- `send_telegram_message`: в поиск всегда идёт `chat` (с алиасами «Избранное»↔Saved Messages), в поле сообщения — `text`; защита от перепутанных аргументов LLM.
- `send_telegram_message` больше не врёт «Сообщение отправлено» при одном только открытии Telegram / неподтверждённом клике; честный fallback «продолжаю через экран».
- «Позвони … через телеграм» идёт в `call_telegram` (VoIP MIME из контактов, в т.ч. `org.telegram.messenger.web`), а не в `send_telegram_message`.
- Повторный long-press Digital Assistant сбрасывает overlay (`onNewIntent` + `EXTRA_INVOCATION_ID`) и заново запускает прослушивание; STT/TTS останавливаются при dismiss / `onStop` / `onDestroy`.
- В overlay статус «Готово» и блок «Ответ» больше не дублируют один и тот же текст.
- `open_app` сообщает человекочитаемый ярлык («Открыто: Контакты»), а не только package name.
- APK `versionName` / `versionCode` теперь берутся из Gradle/CI (`voxVersionName` / `voxVersionCode`) при релизе по тегу, а не остаются `0.1.0` / `1`.
- `open_app` на Android 11+: `<queries>` для launcher-приложений + поиск по ярлыку/алиасам (в т.ч. «телеграмм» → Telegram).
- STT `ERROR_CLIENT (5)` когда Vox — цифровой ассистент по умолчанию: SpeechRecognizer биндится к внешнему `RecognitionService`, не к stub `VoxRecognitionService`.
- HTTP 422 `tools[0]: missing field 'type'`: JSON-сериализатор теперь всегда эмитит `"type":"function"` для tools (`encodeDefaults = true` + `@EncodeDefault`).
- Цифровой помощник не сбрасывается в «Нет» на Android 12–15 / HyperOS: добавлены обязательный `recognitionService` и `VoxRecognitionService`.

### Added
- Авто-ожидание голоса после TTS: микрофон включается строго после `UtteranceProgressListener.onDone` (+ ~300 мс), на экране подтверждения и после обычного ответа; при `NO_MATCH` / `SPEECH_TIMEOUT` — тихое «Готово» без зацикливания.
- Инструмент `get_weather` (SAFE): Open-Meteo + геокодинг, fallback по IP / last-known location / сохранённый город; русская сводка по WMO-кодам.
- `ui_action` click: fallback на clickable-родителя и короткий `dispatchGesture` тап; `canPerformGestures=true`.
- Алиасы `погода` / `weather` в `AppNameMatcher` (MIUI / Google / Яндекс Погода).
- STT-диагностика: список кандидатов RecognitionService, `onReadyForSpeech` / `onBeginningOfSpeech` / `onEndOfSpeech`, сводка RMS (samples/min/max) без спама на каждый колбэк; лог audio focus.
- Инструмент `call_telegram`: прямой Telegram VoIP через `ContactsContract.Data` MIME или честный ReAct-fallback без ложного «Готово».
- Инструмент `create_note`: тело заметки = диктуемый текст, короткий `title` генерирует LLM (или явный заголовок пользователя).
- Модуль `:core-debug`: кольцевой буфер `VoxDebugLog`, редактирование секретов, экспорт диагностики; кнопки «Скопировать / Поделиться / Очистить» на вкладке «Тест».
- Версия в футере Setup (`Vox vX.Y.Z (code)`).
- Вкладка «Модели»: каталог STT/LLM, загрузка через OkHttp с прогрессом, Wi‑Fi guard, выбор активной модели и локальное хранение в `filesDir/models/`.
- Отдельный translucent overlay ассистента (`AssistantOverlayActivity` / `Theme.Vox.AssistantOverlay`) для Digital Assistant / ACTION_ASSIST вместо главного экрана настроек.
- Кнопка «Открыть экран ассистента» на вкладке «Тест».
- Кнопка «Проверить соединение» на экране LLM (ping `/chat/completions`, latency / HTTP-ошибки).
- Подсказка Restricted Settings и кнопка «Открыть „О приложении“» в секции спецвозможностей на Setup.
- Стартовый multi-module Kotlin + Jetpack Compose проект голосового ассистента доступности (minSdk 31, targetSdk 35, arm64-v8a).
- Модули `:app`, `:core-debug`, `:core-llm`, `:core-agent`, `:core-audio-stt`, `:feature-voice-assistant`, `:feature-a11y`.
- OpenAI-compatible LLM-клиент (DeepSeek / custom), локальный stub и `FallbackLlmRouter`.
- Агент с инструментами `open_app`, `send_telegram_message`, `ui_action`, `read_screen` и `ConfirmationGuard` («да» / «отмена»).
- Интеграция Digital Assistant (`VoiceInteractionService`) и TalkBack-safe Accessibility Service.
- Экран настройки (ассистент, a11y, микрофон, HyperOS/MIUI), настройки LLM и тест команд.
- CI: workflow **Build APK** (тесты + артефакты) и **Release APK** (changelog + GitHub Release).
