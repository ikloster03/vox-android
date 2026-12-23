# Proposal: fix pseudo tool-call narration + native alarm/timer

## Why

На Vox 0.14.0 (DeepSeek) запрос «Поставь будильник на 16:30» завершился как `COMPLETED` с ответом:

```
Открыто: Часы
click 27
click 27
click 27.
```

при `tools=[]`: ни `open_app`, ни UI-действий, ни нативного будильника. Модель скопировала сырые строки из отравленной `chat_history` (результаты `open_app` / `ui_action` вида `Открыто: …` + `click <id>` попали в assistant-реплики) вместо real function calling. Антигаллюцинационный nudge не сработал: «поставь будильник» не распознавался как device-action request, а псевдо-команды `click N` отдельно не детектились.

## What Changes

1. **Детектор псевдо-выполнения** (`click <id>`, `long_click`, `open_app`/`type`/`scroll` текстом, `Открыто:`/`Opened:` без tool call) → одноразовый retry-nudge; при повторном провале — локализованная ошибка, не «Готово».
2. **Санитизация chat history**: не сохранять сырые UI-команды в assistant text; при сборке LLM-контекста очищать уже накопленные «отравленные» реплики.
3. **Нативные `set_alarm` / `set_timer`** через `AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER` (+ permission), системный промпт RU/EN требует их для будильника/таймера.
4. **Человекочитаемые tool outputs** для `ui_action` (без `click 27` в истории/фолбэке).
5. **Диагностический дамп памяти и контекста** на экране Диагностики (в общий экспорт + отдельная кнопка копирования): факты, рецепты действий, default apps, окно чата для LLM — без API-ключей.

## Capabilities

- `agent-tools` — pseudo-call guard, set_alarm/set_timer, history sanitize, prompt
- `diagnostics` — memory/context dump for copy/share

## Impact

`CallActionHeuristics` / sanitizer, `AgentOrchestrator`, `BuiltinTools`, `AssistRuntime`, `ChatMemoryStore`, `AndroidManifest`, system prompts, `CommandTestScreen` / `MemoryContextDump`. Release E2E остаётся детерминированным (моки LLM).
