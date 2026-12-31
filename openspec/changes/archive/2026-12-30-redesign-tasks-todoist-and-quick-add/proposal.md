# Proposal: Todoist-style Tasks UI + shared Quick-Add sheet

## Why

Вкладка «Задачи» уже есть (offline SQLite), но UX всё ещё «список + полный экран редактора». Нужна Todoist-эстетика на палитре Vox (forest green, **не** синий Todoist): фильтры Входящие / Сегодня / Предстоящее, карточки с круглым чекбоксом, детальный bottom sheet задачи. Создание задач/фактов/пунктов плана через полноэкранные редакторы медленное у клавиатуры — нужен общий Quick-Add bar над IME на трёх экранах.

## What Changes

1. **Shared `VoxQuickAddSheet`** — Todoist-style elevated card над клавиатурой (`imePadding()`), auto-focus, borderless input, горизонтальные chips + primary submit; строго `MaterialTheme.colorScheme`; TalkBack RU+EN.
2. **Tasks tab redesign** — header с названием вида/проекта, pills «Входящие / Сегодня / Предстоящее / проекты / + Проект», карточки строк, FAB → Quick-Add, тап по задаче → detail ModalBottomSheet (даты, описание, share, delete с confirm). Offline store и voice tools без регрессий.
3. **Memory Facts** — FAB открывает Quick-Add («Новый факт») вместо навигации на create-редактор; edit по тапу остаётся full-screen.
4. **Plan** — FAB открывает Quick-Add («Новая задача в план»); edit/resume/stop остаются на editor page.
5. **Тесты** — unit/logic для Quick-Add submit, view filters, detail edit; `openspec validate --strict`; lint/unit/assemble + `releaseE2eSmokeTest` ×2.

## Capabilities

- `quick-add-ui` (add) — общий контракт Quick-Add bottom sheet
- `offline-tasks` (add) — Todoist-style Tasks UI на Vox palette (capability ещё не в main specs)
- `task-plan` (modify) — Plan FAB → Quick-Add create
- `chat-ui` (modify) — Memory Facts FAB → Quick-Add create
- `compact-list-ui` (modify) — Tasks rows/detail sheet chrome notes

## Impact

Compose UI в `:app` (Tasks/Memory/Plan, shared components), опционально `TaskDueFilter.UPCOMING` в `:core-data`, строки RU/EN, unit-тесты. 4 корневые вкладки и Release E2E без изменений контракта. **Не мержить** без зелёных проверок; PR только на review.
