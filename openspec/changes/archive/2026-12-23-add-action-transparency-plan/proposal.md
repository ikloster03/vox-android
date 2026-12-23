# Proposal: action transparency + Plan tasks

## Why

Незрячий пользователь постоянно работает с TalkBack (Xiaomi / HyperOS) и не видит, что делает ассистент на экране. Сейчас ReAct и UI-адаптеры (Telegram, `ui_action`, `open_app`) выполняют шаги молча: нет понятной озвучки шагов, нет визуальной подсветки целевого элемента для зрячих помощников, нет автопаузы при вмешательстве пользователя и нет места, где можно сохранить / продолжить прерванную задачу. Нужна прозрачность автоматизации и управление планом задач.

## What Changes

1. **Неинтерактивный a11y-оверлей** (`TYPE_ACCESSIBILITY_OVERLAY` из `VoxAccessibilityService`) — светящаяся рамка, подсветка `Rect` целевого узла, верхняя плашка статуса; полностью скрыт от TalkBack; окно игнорируется `AccessibilityWindowPicker` / `ScreenDistiller`.
2. **Единый координатор шагов** (`ActionExecutionTracker` + озвучка) — визуал + короткий человеческий голос + подробные логи (`ActionStep` / `ActionOverlay` / `Plan`) без технических деталей в речи.
3. **Автопауза при вмешательстве пользователя** + голосовые «пауза» / «что делалось последнее?» / «продолжи»; сохранение в План со статусом `PAUSED` и `lastCompletedStep`.
4. **Вкладка «План»** в нижней капсуле (3 пункта: Чат / План / Настройки) + экран CRUD + `PlanRepository` (JSON + StateFlow).
5. **LLM tools**: `list_plan_tasks`, `add_plan_task`, `edit_plan_task`, `delete_plan_task` (SENSITIVE), `pause_current_task`, `get_last_action`, `resume_plan_task` + обновление system prompt.

## Capabilities

- `action-transparency` (новая) — оверлей, трекер шагов, автопауза, озвучка
- `task-plan` (новая) — хранилище и UI «План», голосовые инструменты плана
- `app-navigation` (MODIFIED) — третья корневая вкладка «План», бейдж
- `agent-tools` (MODIFIED) — новые SAFE/SENSITIVE tools и промпт

## Impact

`:feature-a11y` (оверлей, markVoxAction, события вмешательства), `:core-agent` (трекер, форматтер шагов, tools, prompt), `:app` (PlanRepository, PlanScreen, навигация, AssistRuntime). Release E2E и unit-тесты навигации обновляются под 3 вкладки. Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
