# Proposal: Redesign Notes tab in Pure Writer UI (Vox forest-green)

## Why

The Notes tab currently uses a compact list + nested editor. Users want a Pure Writer–style distraction-free writing surface as the primary Notes experience: full-screen editor first, notes drawer for chapters, notebooks bottom sheet — while keeping Vox’s dark forest-green `MaterialTheme.colorScheme` (never Pure Writer white/blue) and preserving offline SQLite, voice tools, `.txt` share, and TalkBack from the Notes stack.

## What Changes

1. **Notes root surface** — Opening «Заметки» lands in a calm full-screen editor for the last-opened / most-recently-updated note (or an empty canvas). Auto-save to `VoxNotesStore`. Floating top bar (drawer / editable title / overflow+share) and word/position counter; floating bottom notebook pill + `+` above the root bottom nav pill (tucked when IME is open).
2. **Notebooks ModalBottomSheet** — «Блокноты» / «Notebooks» with All filter, notebook rows (icon, name, check on active, count), create/rename/delete (delete with confirmation).
3. **Notes ModalNavigationDrawer** — «Заметки (N)» list with search, sort (newest/title), preview + metadata, active highlight in Vox primary tokens, delete with confirmation.
4. **TalkBack** — Explicit RU+EN `contentDescription` / `stateDescription` on drawer, share/overflow, word counter, notebook pill, `+`, notebook rows, note rows.
5. **Navigation** — Four root tabs unchanged; Pure Writer editor is the Notes **root** tab so the floating pill stays visible. Nested `vox_note/{id}` may remain for deep links; primary UX no longer requires list → nested editor.
6. **Tests** — Word counter + selection/filter/sort helpers; existing notes/store/tools/E2E stay green.

## Capabilities

- `offline-notes` (modify) — Pure Writer UI as primary Notes surface; drawer + notebooks sheet; a11y
- `app-navigation` (modify) — Notes root keeps bottom pill; editor-as-root (not pill-hiding nested as primary path)
- `compact-list-ui` (modify) — Notes primary chrome is Pure Writer editor, not compact list+FAB

## Impact

`:app` Notes Compose UI + strings; small pure Kotlin helpers + unit tests; OpenSpec deltas. No SQLite schema / `vox_notes_*` tool contract changes. Do not merge without `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, and `releaseE2eSmokeTest` ×2.
