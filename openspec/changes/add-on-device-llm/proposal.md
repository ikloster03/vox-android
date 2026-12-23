# Proposal: add real on-device (offline) LLM

## Why

Сейчас `LlmProviderKind.LOCAL` и офлайн-fallback в `FallbackLlmRouter` ведут на `LocalLlmStubProvider` (`local-stub`), который всегда отвечает ошибкой «модель ещё не подключена». Пользователю нужен реальный инференс на устройстве (Android 16 / arm64-v8a / 16 KB pages), явные режимы Облако / Только офлайн / Гибрид, каталог и импорт моделей, а также tool calling для локальных 1B–3B моделей без OpenAI function-calling API.

## What Changes

1. **Движок** — Maven-зависимость Google MediaPipe Tasks GenAI (`com.google.mediapipe:tasks-genai`), интерфейс `OnDeviceLlmEngine` + реализация MediaPipe; ленивая загрузка из `filesDir/llm_models/`, выгрузка при смене модели / OOM, отмена генерации, IO/Default диспетчеры.
2. **Tool calling** — компактный системный промпт с JSON-форматом `<tool_call>{"name":"...","arguments":{...}}</tool_call>` и `OnDeviceToolCallParser` → стандартные `ToolCall` для `AgentOrchestrator`.
3. **Режимы** — `LlmExecutionMode`: `CLOUD_ONLY`, `LOCAL_ONLY`, `HYBRID_FALLBACK`; понятное локализованное сообщение, если локальная модель не скачана/не выбрана (без фиктивного stub-ответа).
4. **UI «Локальная LLM»** — страница в Настройках: режим, статус движка/модели, каталог (.task/.bin), скачивание с прогрессом/отменой, выбор, удаление, импорт через `OpenDocument`, `maxTokens` / `temperature`.
5. **Диагностика** — в dump: режим, движок, активная модель, число скачанных, последняя ошибка/латентность (без секретов).
6. **i18n** — полный паритет EN/RU; unit-тесты store/parser/routing/parity.

## Capabilities

- `on-device-llm` (новая) — движок, store, режимы, каталог/импорт, tool-call формат
- `app-navigation` (MODIFIED) — маршрут и пункт хаба «Локальная LLM»
- `agent-tools` (MODIFIED) — локальный tool-call парсинг совместим с оркестратором

## Impact

`:core-llm` (интерфейсы, роутер, парсер, промпт); `:app` (MediaPipe adapter, model store/UI, `LlmFactory`, diagnostics, strings); зависимость MediaPipe AAR; unit-тесты; Release E2E hub destinations (+1). Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
