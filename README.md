# Vox — голосовой ассистент доступности для Android

Vox — Kotlin + Jetpack Compose стартер голосового ассистента, который работает **рядом с TalkBack** (не вместо него). Целевая платформа: Android 12+ (`minSdk 31`, `targetSdk 35`), ABI `arm64-v8a` (Snapdragon 8 Gen 2 и аналоги).

## Архитектура

| Модуль | Назначение |
|--------|------------|
| `:app` | Compose UI (русский): статус настройки, LLM-провайдер, тест команд |
| `:core-debug` | Кольцевой `VoxDebugLog`, редактирование секретов, экспорт диагностики |
| `:core-llm` | `LlmProvider`, OpenAI-compatible клиент, локальный stub, `FallbackLlmRouter` |
| `:core-agent` | Оркестратор, реестр инструментов, `ConfirmationGuard` («да» / «отмена») |
| `:core-audio-stt` | `SttEngine`, exclusive AudioFocus, Sherpa-ONNX scaffold, fallback `SpeechRecognizer` |
| `:feature-voice-assistant` | Digital Assistant: `VoiceInteractionService` + `ACTION_ASSIST` |
| `:feature-a11y` | `VoxAccessibilityService`, `ScreenDistiller`, Telegram + TalkBack bridge |

Инструменты агента: `open_app`, `send_telegram_message`, `ui_action`, `read_screen`. Чувствительные действия (сообщения и т.п.) требуют явного голосового подтверждения.

## Сборка локально

```bash
./gradlew testDebugUnitTest assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Нужны JDK 17 и Android SDK 35 (путь в `local.properties` → `sdk.dir=...`).

## GitHub Actions

| Workflow | Когда | Что делает |
|----------|--------|------------|
| **CI Checks** (`.github/workflows/ci.yml`) | `push` на `main`, PR, ручной запуск | Валидация Gradle Wrapper, unit-тесты, Android Lint (+ отчёты) |
| **Build APK** (`.github/workflows/build-apk.yml`) | `push` на `main`, PR, ручной запуск | `testDebugUnitTest` + `assembleDebug` (и release APK при наличии signing secrets), артефакты |
| **Release APK** (`.github/workflows/release.yml`) | тег `v*` или ручной запуск | Тесты, APK, changelog, GitHub Release с SHA-256 |

### Скачать debug APK из CI

1. **Actions** → **Build APK** → нужный прогон → артефакт `vox-debug-apk`.

### Опубликовать релиз

Через тег:

```bash
git tag v0.1.0
git push origin v0.1.0
```

Или вручную: **Actions** → **Release APK** → **Run workflow** — выберите SemVer bump (`patch` / `minor` / `major`; по умолчанию `patch`), при необходимости отметьте pre-release. Workflow сам найдёт последний стабильный тег `vX.Y.Z`, посчитает следующий (если тегов ещё нет — от `0.0.0`) и создаст GitHub Release с новым тегом на текущем коммите.

История изменений ведётся в [CHANGELOG.md](CHANGELOG.md) (Keep a Changelog).

## Установка рядом с TalkBack

1. Установите debug/release APK.
2. **Цифровой ассистент по умолчанию**  
   Настройки → Система → Язык и ввод → Цифровой ассистент / Voice input → выберите **Vox**.  
   После этого длинное нажатие Power / Home / кнопка гарнитуры запускает `VoiceInteractionSession` (с haptic + звуковым сигналом и exclusive AudioFocus, чтобы TalkBack замолчал на время записи).
3. **Служба спецвозможностей**  
   Настройки → Спецвозможности → включите **Vox**, **не отключая TalkBack**.  
   Vox использует семантические действия (`ACTION_CLICK` / `ACTION_SET_TEXT` / `ACTION_SCROLL_FORWARD`), а не тапы по координатам.
4. **Микрофон** — разрешите в карточке приложения или на экране «Настройка» в Vox.

### HyperOS / MIUI (Xiaomi)

На HyperOS/MIUI дополнительно:

- **Автозапуск** — Security / Разрешения → Автозапуск → разрешите Vox.
- **Батарея** — без ограничений / «Нет ограничений» для Vox, иначе ассистент и a11y-сервис будут убиваться в фоне.
- В приложении Vox на экране «Настройка» есть быстрая ссылка на эти экраны.

## Настройка LLM

Экран **LLM** в приложении:

| Провайдер | Что указать |
|-----------|-------------|
| **DeepSeek** | `baseUrl` по умолчанию `https://api.deepseek.com/v1`, модель `deepseek-chat`, ваш API-ключ |
| **Custom OpenAI-compatible** | URL своего OpenRouter / Groq / OpenAI / Ollama / vLLM (`…/v1`), модель, ключ, доп. заголовки |
| **Локальная модель** | Stub под MNN-LLM / llama.cpp JNI — подключите веса позже |

API-ключ хранится в **EncryptedSharedPreferences** (Android Keystore).  
Переключатель **офлайн-fallback** переключает на локальный провайдер при сетевых ошибках.

## Тест команд

Экран **Тест**: введите текст или нажмите «Голосовая команда» (сначала работает системный `SpeechRecognizer`; Sherpa-ONNX / Parakeet Ultra INT8 + Silero VAD — scaffold в `:core-audio-stt`). В выводе — ответ ассистента, tool calls и сжатый JSON экрана от `ScreenDistiller`.

## Лицензия

MIT — см. [LICENSE](LICENSE).
