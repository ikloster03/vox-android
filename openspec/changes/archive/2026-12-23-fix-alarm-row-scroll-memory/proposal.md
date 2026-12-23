# Proposal: fix alarm row context, scroll-without-node, tool-step glue, time slots

## Why

На Vox 0.15.0 (Xiaomi, DeepSeek) запрос «Отмени будильник на 16:30» привёл к четырём связанным сбоям:

1. В `read_screen` у тумблеров списка одинаковые метки «Включено»/«Выключено» без привязки к строке — модель выключила **11:30** вместо **16:30**.
2. `ui_action` `scroll` без `node` вернул `error: node required` вместо выбора `scrollable=true` контейнера.
3. В финальный ответ и `ChatMemoryStore` попала сырая склейка шагов/ошибок (`Открыто: Часы error: node required Прокручиваю экран Нажимаю …`).
4. `ActionSlotParameterizer` превратил `поставь будильник на 16:30` в `поставь будильник на {recipient}:30` (цифра `16` как recipient).

## What Changes

1. **`"row"` в JSON снимка** (`ScreenDistiller`): для повторяющихся Switch/CheckBox/кнопок с generic-метками — компактный текст соседних узлов той же горизонтальной полосы; системный промпт RU/EN требует сверять `row` + `top..bottom` и перепроверять экран после клика.
2. **`ui_action` scroll без node**: автовыбор наибольшего видимого `scrollable=true` узла; алиасы `scroll_up` / `scroll_down` / `direction`.
3. **Человеческий fallback**: не склеивать сырые tool outputs / `error: …` / step-TTS в ответ и chat history — локализованный итог.
4. **Слоты ActionMemory**: `{time}` для `HH:MM`; цифры/время/длительности никогда не `{recipient}`.

## Capabilities

- `accessibility-snapshot` — row context on distilled interactive list controls
- `agent-tools` — scroll without node, prompt row rules, clean tool fallback / chat sanitize
- `action-memory` — time vs recipient slot extraction

## Impact

`:feature-a11y` (`ScreenDistiller`), `:app` (`AssistRuntime`, `CommandTestScreen`, `ActionSlotParameterizer`), `:core-agent` (`AgentOrchestrator`, `PseudoToolNarration`, system prompts). Unit tests + Release E2E smoke ×2. Не мержить без ревью.
