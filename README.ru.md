[English](README.md) · **Русский**

# Vox — голосовой ассистент доступности для Android

<p align="center">
  <img src="docs/vox-voice.png" width="160" height="160" alt="Логотип Vox — мятное речевое облако с тремя полосами звуковой волны на тёмно-зелёном фоне" />
</p>

Vox — Kotlin + Jetpack Compose стартер голосового ассистента, который работает **рядом с TalkBack** (не вместо него). Целевая платформа: Android 12+ (`minSdk 31`, `targetSdk 35`), ABI `arm64-v8a` (Snapdragon 8 Gen 2 и аналоги).

## Архитектура

| Модуль | Назначение |
|--------|------------|
| `:app` | Compose UI (русский и английский): статус настройки, LLM-провайдер, тест команд |
| `:core-data` | Локальное хранение данных |
| `:core-debug` | Кольцевой `VoxDebugLog`, редактирование секретов, экспорт диагностики |
| `:core-llm` | `LlmProvider`, OpenAI-compatible клиент, локальный stub, `FallbackLlmRouter` |
| `:core-agent` | Оркестратор, реестр инструментов, `ConfirmationGuard` («да» / «отмена») |
| `:core-audio-stt` | `SttEngine`, exclusive AudioFocus, TinyASR (on-device), `SpeechRecognizer` |
| `:feature-voice-assistant` | Digital Assistant: `VoiceInteractionService` + `ACTION_ASSIST` |
| `:feature-a11y` | `VoxAccessibilityService`, `ScreenDistiller`, Telegram + TalkBack bridge |

Инструменты агента: `open_app`, `send_telegram_message`, `ui_action`, `read_screen`. Удаление всегда требует подтверждения. Если канал не указан и приложение по умолчанию не выбрано, Vox уточнит выбор.

## Сборка локально

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
./gradlew releaseE2eSmokeTest   # анти-флап Release E2E (обязательный gate релиза)
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

Нужны JDK 17 и Android SDK 35 (путь в `local.properties` → `sdk.dir=...`).

### Release E2E smoke

Детерминированный набор `ru.vox.assistant.releasee2e.*` (мок LLM/погоды, без сети и эмуляторов): голосовой цикл + auto-STT, подтверждение Telegram, safe tools, анти-галлюцинация `[tools_used]`, устойчивость STT, fallback клика. Перед публикацией APK его прогоняет **Release APK**. Подробности — в `AGENTS.md`.

### OpenSpec / CodeGraph / Conventional Commits

- Spec-driven изменения: `openspec/` (+ `AGENTS.md`, `.cursor/rules/`)
- Граф кода: `codegraph.json`, `./scripts/codegraph.sh`, MCP `.cursor/mcp.json`
- Коммиты: Conventional Commits (`commitlint.config.cjs`); локально `npm ci` + husky `commit-msg`
- Release notes: `changelogen` через `scripts/generate-release-notes.mjs` в **Release APK**

## GitHub Actions

| Workflow | Когда | Что делает |
|----------|--------|------------|
| **CI Checks** (`.github/workflows/ci.yml`) | `push` на `main`, PR, ручной запуск | Валидация Gradle Wrapper, unit-тесты, Android Lint (+ отчёты), проверка сборки `assembleDebug` (без загрузки APK) |
| **Commitlint** (`.github/workflows/commitlint.yml`) | PR | Conventional Commits: заголовок PR + коммиты |
| **Release APK** (`.github/workflows/release.yml`) | тег `v*` или ручной запуск | Unit-тесты, **Release E2E smoke**, APK, changelogen notes, GitHub Release с SHA-256 |

APK публикуется только через **Release APK** (GitHub Releases). CI проверяет, что проект собирается, но не загружает APK-артефакты.

### Подпись release APK (GitHub Secrets)

Чтобы обновления ставились поверх предыдущего релиза без «удалите старое приложение», нужен **постоянный** keystore. Добавьте в репозиторий четыре Secrets (**Settings → Secrets and variables → Actions**):

| Secret | Назначение |
|--------|------------|
| `VOX_KEYSTORE_BASE64` | Keystore (`.jks` / `.keystore`), закодированный в base64 |
| `VOX_KEYSTORE_PASSWORD` | Пароль хранилища |
| `VOX_KEY_ALIAS` | Alias ключа |
| `VOX_KEY_PASSWORD` | Пароль ключа |

Одноразовая генерация и кодирование (локально; **не коммитьте** `.jks`):

```bash
keytool -genkeypair -v -keystore vox-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias vox \
  && base64 -w0 vox-release.jks | pbcopy   # или: base64 -w0 vox-release.jks > vox-release.jks.b64
```

Локально release можно собрать так же через Gradle properties / env (`voxKeystorePath` / `VOX_KEYSTORE_PATH`, …). Без секретов workflow публикует debug-signed APK с предупреждением в логе и в теле релиза.

### Опубликовать релиз

Через тег:

```bash
git tag v0.1.0
git push origin v0.1.0
```

Или вручную: **Actions** → **Release APK** → **Run workflow** — выберите SemVer bump (`patch` / `minor` / `major`; по умолчанию `patch`), при необходимости отметьте pre-release. Workflow сам найдёт последний стабильный тег `vX.Y.Z`, посчитает следующий (если тегов ещё нет — от `0.0.0`) и создаст GitHub Release с новым тегом на текущем коммите.

История изменений ведётся в [CHANGELOG.md](CHANGELOG.md) (Keep a Changelog). Тело GitHub Release дополнительно собирается из Conventional Commits через `changelogen` (с эвристикой для legacy-сообщений).

## Установка рядом с TalkBack

1. Установите [APK из GitHub Releases](https://github.com/ikloster03/vox-android/releases) или локальную debug-сборку.
2. **Цифровой ассистент по умолчанию**<br>
   Настройки → Система → Язык и ввод → Цифровой ассистент / Voice input → выберите **Vox**.<br>
   После этого длинное нажатие Power / Home / кнопка гарнитуры запускает `VoiceInteractionSession` (с haptic + звуковым сигналом и exclusive AudioFocus, чтобы TalkBack замолчал на время записи).
3. **Служба спецвозможностей**<br>
   Настройки → Спецвозможности → включите **Vox**, **не отключая TalkBack**.<br>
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

API-ключ хранится в **EncryptedSharedPreferences** (Android Keystore).<br>
Переключатель **офлайн-fallback** переключает на локальный провайдер при сетевых ошибках.

## Тест команд

Экран **Тест**: введите текст или нажмите «Голосовая команда». STT: системный `SpeechRecognizer` (Google) или **TinyASR** (на устройстве, модель `en-ru-uk` скачивается в Настройки → Модели). В выводе — ответ ассистента, tool calls и сжатый JSON экрана от `ScreenDistiller`.

## TinyASR — распознавание речи на устройстве

- Выбор движка: **Настройки → Модели** — «Системный (Google)» или «TinyASR (на устройстве)».
- Модель `en-ru-uk.tzf.gz` (~32 МиБ) и Silero VAD (~2 МиБ) скачиваются с Hugging Face по запросу, проверяются по размеру и SHA-256 и распаковываются в каталог приложения (~39 МиБ). В APK модели нет.
- Язык распознавания совпадает с языком приложения (русский или английский). Фраза завершается по детектору конца реплики TinyASR; без речи запись останавливается через 8 с, максимальная длина — 30 с.
- Нативная библиотека `libvox_tinyasr.so` собрана только для `arm64-v8a` и хранится в репозитории. CI сверяет её SHA-256. Пересборка (нужны `rustup` и NDK, версии закреплены в `native/tinyasr/`): `./scripts/build-tinyasr-ndk.sh`.
- Если библиотека или модель недоступна, используется системный распознаватель.
- TinyASR: [github.com/dkaraush/tinyasr](https://github.com/dkaraush/tinyasr), модели [TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR). Лицензия GPL-3.0-or-later с дополнительным разрешением для магазинов приложений. Модели обучены в основном на YODAS v3 (ESPnet, CC BY 3.0), Silero VAD — MIT. Подробности в [NOTICE](NOTICE).

## Лицензия

Исходный код Vox — MIT, см. [LICENSE](LICENSE). Распространение APK с библиотекой TinyASR подпадает под условия GPL-3.0-or-later, см. [NOTICE](NOTICE).

## Участие в проекте

Прочитайте [правила участия](CONTRIBUTING.md) и [кодекс поведения](CODE_OF_CONDUCT.md).
Если хотя бы часть кода написал ИИ, другая модель обязана проверить итоговые изменения
[по чеклисту Vox](docs/llm-review.md). Укажите обе модели и результаты в PR.
Об уязвимостях сообщайте [конфиденциально](SECURITY.md).
