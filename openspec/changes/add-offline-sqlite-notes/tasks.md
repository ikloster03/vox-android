# Tasks: add-offline-sqlite-notes

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas (`offline-notes`, `default-apps`, `app-navigation`, `agent-tools`, `compact-list-ui`)
- [x] `openspec validate add-offline-sqlite-notes --strict`

## 2. Shared SQLite (`:core-data`) v2
- [x] Bump `VoxLocalDbHelper` to v2; `onUpgrade` creates `note_notebooks` / `notes` without touching tasks
- [x] `VoxNotesStore` CRUD / notebooks / search (+ in-memory for pure tests)
- [x] Fragment/paragraph/sentence helpers + voice cursor ops (unit-tested)
- [x] `.txt` export helper (sanitized filename into cache subdir)

## 3. Default Notes App = Vox
- [x] Soft/seed default `ru.vox.assistant` for `DefaultAppCategory.NOTES`
- [x] Known packages + picker include built-in Vox Notes; override still works

## 4. Agent tools + prompts
- [x] `vox_notes_create|list|open|read|navigate|search|edit|delete|notebooks|share` in `VoxNotesTools`
- [x] `NoteVoiceCursorState` per session; delete note/notebook requires ConfirmationGuard
- [x] Wire in `AssistRuntime` / `VoxApp`; FileProvider share; RU+EN prompts (offline, preserve punctuation, ask before spelling fixes)

## 5. UI tab «Заметки»
- [x] Root tabs: Assistant · Tasks · Notes · Settings; nested note editor hides pill
- [x] Notebook chips, search, compact rows (share `.txt` + delete confirm), FAB, editor (title/body/notebook/preserve toggle + voice controls)
- [x] TalkBack RU/EN contentDescriptions + state announcements; i18n strings

## 6. Tests + verification
- [x] Unit: migration v1→v2, store, fragments, export, defaults→Vox, tools confirmation, prompt rules, nav 4 tabs
- [x] `openspec validate add-offline-sqlite-notes --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
