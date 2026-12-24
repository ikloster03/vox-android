## 1. OpenSpec

- [x] Draft proposal, tasks, and delta specs (`offline-notes`, `app-navigation`, `compact-list-ui`)
- [x] `openspec validate --strict` for `redesign-notes-pure-writer-ui`

## 2. Pure helpers + preferences

- [x] `PureWriterWordCounter` (word count + cursor word index) with unit tests
- [x] Notes selection/filter/sort helpers (active note, drawer list, notebook filter) with unit tests
- [x] Persist last-opened note id for Notes tab restore

## 3. Pure Writer Notes UI

- [x] Replace Notes list root with distraction-free editor (title, body, auto-save, imePadding)
- [x] Top floating bar: drawer pill, centered title, share + overflow (preserve toggle, fragments, delete+confirm)
- [x] Word/position counter pill
- [x] Bottom notebook pill + circular `+` above root bottom nav; hide/tuck when IME open
- [x] Notebooks `ModalBottomSheet` (All, list, create/rename/delete+confirm)
- [x] Notes `ModalNavigationDrawer` (search, sort, rows, active tint, delete+confirm)
- [x] RU+EN TalkBack strings and semantics on all new controls

## 4. Navigation / legacy editor

- [x] Keep four root tabs; Notes root shows floating pill
- [x] Nested `vox_note` route remains for deep links / tests; primary Notes UX is root editor

## 5. Verification

- [x] Existing `VoxNotesStore` / fragment / export / `vox_notes_*` / nav unit tests green
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
