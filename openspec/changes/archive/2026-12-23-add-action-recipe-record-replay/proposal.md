# Proposal: action recipe record, local replay, LLM fallback + self-heal

## Why

Этап 1 дал `ActionMemoryStore` и UI «Память → Действия», но рецепты ещё не пишутся и не прогоняются. Повторяющиеся UI-задачи каждый раз гоняют полный ReAct по дереву экрана через LLM — медленно и дорого. Нужен Этап 2: автозапись успешных цепочек, локальный авто-прогон по устойчивым селекторам и безопасный fallback на LLM с самовосстановлением рецепта.

## What Changes

- Расширить модели `ActionRecipe` / `ActionRecipeStep` полями `intentKey`, слотов, `successCount` / `failCount`, `appVersionCode`, `lastUsedAt` (обратная совместимость JSON).
- `ActionRecipeRecorder`: после успешных `open_app` / `ui_action` строить устойчивый `ActionNodeSelector` (не ephemeral `id`), параметризовать слоты по фрагментам запроса; при успешном многошаговом UI-ходе сохранять/обновлять рецепт; пропускать деструктивные удаления и прерванные/ошибочные ходы.
- `ActionRecipeMatcher` + `ActionRecipeReplayer`: перед LLM сопоставлять запрос с `enabled` рецептами (`intentKey` + `packageName`/`DefaultAppsStore`); локально выполнять шаги через `NodeRematchPolicy` + `ScreenSnapshotWaiter` без отправки дерева в LLM; полная интеграция с оверлеем / TTS / автопаузой / Планом / `VoxDebugLog` (`ActionMemory:*`).
- При промахе селектора / неожиданном пакете / смене `appVersionCode` — не кликать вслепую; `failCount++`, при `failCount >= 3` → `enabled = false`; передать контекст выполненных шагов в `AgentOrchestrator`; при успешном LLM-fallback — self-heal селекторов и сброс `failCount`.
- UI «Память → Действия»: статистика, статус отключения по ошибкам, версия приложения, слоты и шаги.

## Capabilities

### Modified Capabilities

- `action-memory`: автозапись, матчинг, авто-прогон, heal/disable, расширенные поля рецепта.
- `agent-tools`: точка входа до ReAct — попытка локального прогона; LLM-fallback с контекстом шагов.
- `chat-ui`: детализация списка/экрана рецепта (stats, slots, disabled-by-errors).

## Impact

- Модули: `:app` (data/policy/replay + session wiring + UI), `:feature-a11y` (rematch helper for selectors), unit tests.
- Release E2E: детерминизм сохраняется (smoke без живого a11y-дерева; путь рецепта покрыт unit-тестами).
- Не меняет confirmation gate для destructive tools; рецепты с удалением не сохраняются.
