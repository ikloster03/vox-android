# Proposal: Offline SQLite Notes tab + voice editing tools

## Why

Пользователь хочет встроенные офлайн-заметки Vox (SQLite) с блокнотами, вкладку «Заметки» в нижней навигации, шеринг `.txt` через FileProvider, голос через нативные `vox_notes_*` (чтение/навигация/поиск/хирургическое редактирование фрагментов, сохранение оригинальной пунктуации по запросу), и чтобы категория «Заметки» в «Приложения по умолчанию» по умолчанию указывала на Vox (`ru.vox.assistant`) — без MCP и без кликов по чужому UI. Это финальный PR стека поверх offline Tasks (shared `vox_local.db`).

## What Changes

1. **`:core-data`** — bump `vox_local.db` v1→v2: таблицы `note_notebooks` / `notes` + non-destructive `onUpgrade`; `VoxNotesStore` (CRUD, фильтры, search); pure Kotlin fragment/cursor helpers; `.txt` export helper для FileProvider.
2. **Default Notes App = Vox** — soft/seed default `ru.vox.assistant` для `DefaultAppCategory.NOTES`; пользователь может выбрать другое приложение.
3. **Нативные agent tools** — `vox_notes_create|list|open|read|navigate|search|edit|delete|notebooks|share`; delete (заметок и блокнотов) через confirmation gate; per-session `NoteVoiceCursorState`; RU/EN промпты: при дефолте Vox — сразу offline tools; preserve_original_text; permission before spelling/grammar fixes.
4. **Вкладка «Заметки»** — root tabs: Ассистент · Задачи · Заметки · Настройки; chips блокнотов, компактные строки, FAB, editor screen, share `.txt` / delete + TalkBack RU/EN.
5. **Тесты** — migration, store/fragments/export, defaults, tools/prompts, nav 4 tabs, Release E2E ×2.

## Capabilities

- `offline-notes` (new) — SQLite schema v2, store, fragment helpers, `.txt` export, UI tab
- `default-apps` (modify) — NOTES defaults to Vox package
- `app-navigation` (modify) — four root tabs including Notes
- `agent-tools` (modify) — `vox_notes_*` + voice cursor + prompt policy
- `compact-list-ui` (modify) — Notes list consumes compact row/FAB patterns

## Impact

Extends `:core-data`; `:app` UI/nav/i18n/defaults/FileProvider; `:core-agent` tools + prompts + confirmation for notebook delete; unit + Release E2E. Не мержить без `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, `releaseE2eSmokeTest` ×2. Stacked on Tasks PR branch (не на `main`).
