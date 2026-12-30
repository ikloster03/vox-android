# Proposal: fix Plan resume duplicates, overlay pause, input gap, false auto-pause

## Why

На Xiaomi 17 (HyperOS / Android 16, TalkBack) в Vox 0.9.2 по скриншотам и диагностическому логу:

1. Капсула «Сообщение» касается плавающего нижнего меню вплотную (`0.dp`).
2. «Продолжить» в Плане создаёт дубликаты задач (`superseded_by_ui_resume` / `interrupted_by_new_task`) и наращивает «Уже сделано ранее: …» в `details`.
3. `TYPE_VIEW_SCROLLED` от самого Telegram (~800 ms после `send_telegram_message`) даёт ложную автопаузу; оверлей остаётся висеть с «На паузе».
4. Кнопка «Удалить» в карточке `PAUSED` сжимается в полоску и недоступна.
5. После паузы/прерывания ввод в чат подтупливает — висящий оверлей и лишняя работа a11y.

## What Changes

- Увеличить резерв под плавающую капсулу: явный зазор ~10–12.dp между composer и pill при закрытой IME (контракт PR #22 сохраняется).
- Resume из UI/голоса **переиспользует** `planTaskId`: `IN_PROGRESS` → при успехе `COMPLETED`; без новой копии и без `PAUSED` с `interrupted_by_new_task` / `superseded_by_ui_resume` для той же задачи. Контекст шага — в `lastCompletedStep`, без накопления «Уже сделано ранее» в `details`.
- Автопауза: убрать `TYPE_VIEW_SCROLLED` из триггеров; только клик / ввод / явный touch interaction вне окна `VoxActionMarker`.
- При `PAUSED` / отмене / ошибке / завершении / удалении — немедленный `detach` оверлея (не chrome «На паузе»).
- Кнопки карточки Плана: две строки / `FlowRow`, таргеты ≥48.dp; удаление в любом статусе с отменой активного run и снятием оверлея.
- Очистка ресурсов: detach оверлея, корректный cancel session; не гонять тяжёлый distill при фокусе в `ru.vox.assistant` / без активного run.

## Capabilities

### Modified Capabilities

- `chat-ui`: зазор composer ↔ floating pill
- `app-navigation`: `CONTENT_GAP` / above-pill gap + navigationBars
- `task-plan`: resume без дублей; layout кнопок; delete любого статуса
- `action-transparency`: политика автопаузы; скрытие оверлея на PAUSED; очистка

## Impact

- `ActionTransparencyCoordinator`, `AgentSessionController`, `PlanScreen`, `PlanRepository`
- `UserInterventionPolicy`, `ActionHighlightOverlay`, `VoxAccessibilityService`
- `VoxBottomBarStyle` / `MainActivity` content gap
- Unit + Release E2E smoke
