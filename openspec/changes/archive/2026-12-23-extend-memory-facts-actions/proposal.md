# Proposal: extend memory facts + auto-extract + actions subsection

## Why

Память Vox сейчас — плоский список строк без категорий/источника и без фонового извлечения устойчивых фактов из диалога. Пользователю неудобно вручную заносить всё через `remember_fact`, а экран «Память» не готов к будущим сценариям действий (рецепты UI). Нужен Этап 1: расширенная модель фактов, фоновый `AutoFactExtractor` и каркас «Действия» с `ActionMemoryStore`.

## What Changes

- Расширить `MemoryFact` полями `category`, `source`, `updatedAt` с дефолтами (обратная совместимость со старым `memory.json`).
- Обновить `ChatMemoryStore` (CRUD с метаданными, дедуп по нормализованному тексту, лимит/сортировка фактов в промпте по свежести).
- Добавить фоновый `AutoFactExtractor`: после завершённого хода диалога асинхронно запрашивать у LLM JSON-операции add/update/delete/skip; не блокировать TTS; не запускать на `local-stub` и технических репликах.
- Добавить `ActionMemoryStore` + модели `ActionRecipe` / шаги / селекторы (`filesDir/action_memory.json`) — CRUD и UI без автозаписи/авто-прогона (Этап 2).
- Разделить экран «Память» на компактные подразделы **«Факты | Действия»** (segmented control, TalkBack `Role.Tab`, редакторы, пустые состояния).

## Capabilities

### New Capabilities

- `action-memory`: персистентные рецепты действий (каркас для Этапа 2), список/CRUD/enable/rename.

### Modified Capabilities

- `chat-ui`: Memory root с переключателем «Факты | Действия», мета-строки фактов, экран рецепта.
- `agent-tools`: фоновое автоизвлечение долгосрочных фактов после хода; расширенная память в промпте.

## Impact

- Модули: `:app` (data + UI + wiring), тесты `:app`; промпт-факты через существующий `memoryFactsProvider`.
- Файлы: `memory.json` (совместимо), новый `action_memory.json`.
- Release E2E: детерминизм сохраняется (экстрактор пропускается на stub / не блокирует turn).
- Этап 2 (автозапись рецептов / авто-прогон) **не** входит в этот change.
