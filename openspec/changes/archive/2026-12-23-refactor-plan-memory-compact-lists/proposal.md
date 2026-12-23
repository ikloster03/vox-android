# Proposal: Compact Plan & Memory lists (shared chrome)

## Why

Экраны «План» и «Память» показывают громоздкие карточки с полным текстом и текстовыми кнопками «Редактировать» / «Удалить». Список «Выполненные» занимает основную вкладку. Кнопка «Добавить» — широкая полоса сверху. Нужен компактный Telegram-style список (≤2 строки), FAB над pill-меню, отдельные страницы редактирования и страница «Выполненные», единый chrome для обеих вкладок, строго в палитре Vox и с полной TalkBack-поддержкой.

## What Changes

1. **План — компактный список** — строки ≤2 линии (заголовок + статус/шаг с ellipsis); удаление иконкой корзины (≥48.dp, подтверждение); опционально Play/Stop для активных/паузы; выполненные убраны с корня.
2. **План — навигация** — тап по строке → экран редактирования задачи (Назад + поля + действия); FAB «+» справа внизу с отступом 12–16.dp над pill; ссылка «Выполненные · N» → отдельная страница выполненных в том же формате.
3. **Память — та же стилистика** — компактные строки ≤2 линии; удаление иконкой с подтверждением; тап → экран редактирования/создания; FAB добавления с тем же отступом над pill.
4. **Общий UI** — переиспользуемые `CompactListRow` / `VoxAbovePillFab` (и метрики) на `MaterialTheme.colorScheme`, Role.Button, contentDescription, таргеты ≥48.dp.
5. **Тесты + OpenSpec** — маршруты Plan/Memory nested, форматтеры строк, FAB metrics, editFact; `openspec validate --strict`; зелёные lint/unit/assemble и `releaseE2eSmokeTest` ×2.

## Capabilities

- `compact-list-ui` (add) — общий контракт компактной строки и FAB над pill
- `task-plan` (modify) — компактный Plan UI, экран задачи, страница «Выполненные»
- `chat-ui` (modify) — компактный Memory UI и экран факта
- `app-navigation` (modify) — nested маршруты Plan/Memory, скрытие pill

## Impact

Compose UI в `:app` (`PlanScreen`, `MemoryScreen`, shared components, `VoxNavigation`, `MainActivity`), `ChatMemoryStore.editFact`, строки, unit-тесты. Release E2E nav-контракты сохраняются (4 корневые вкладки). Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
