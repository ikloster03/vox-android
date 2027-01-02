# offline-notes Specification

## Purpose

Built-in offline Vox Notes: local SQLite notebooks/notes, the Notes tab with `.txt` share, and native `vox_notes_*` voice editing tools when Vox is the default Notes app.

## Requirements

### Requirement: Shared offline SQLite for Vox notes (DB v2)
The system SHALL persist note notebooks and notes in local SQLite (`vox_local.db`) via `SQLiteOpenHelper` in `:core-data`, offline-only. Database version SHALL bump from 1 to 2 with a non-destructive `onUpgrade` that creates Notes tables without altering existing `task_projects` / `tasks` data.

#### Scenario: Upgrade preserves tasks
- **WHEN** an existing v1 database with tasks is upgraded to v2
- **THEN** `note_notebooks` and `notes` tables exist and all previous task rows remain intact

#### Scenario: Schema covers notebooks and note fields
- **WHEN** the database is created at v2 or upgraded to v2
- **THEN** it includes `note_notebooks` (id, unique non-empty name, created_at_ms, sort_order) and `notes` (id, title, content, nullable notebook_id FK ON DELETE SET NULL, preserve_original_text 0/1, created_at_ms, updated_at_ms)

#### Scenario: Deleting a notebook nulls note notebook_id
- **WHEN** a notebook that has notes is deleted
- **THEN** those notes remain and their `notebook_id` becomes null

### Requirement: VoxNotesStore repository
The system SHALL expose `VoxNotesStore` with CRUD for notebooks and notes, filtering by notebook, full-text substring search across notes and inside a single note, and helpers for fragment-aware reading/editing.

#### Scenario: Filter notes by notebook and query
- **WHEN** the store is asked for notes in notebook «Работа» matching query «встреча»
- **THEN** only matching notes in that notebook are returned

#### Scenario: preserve_original_text flag is stored
- **WHEN** a note is created or updated with `preserve_original_text=true`
- **THEN** the flag persists and is returned on subsequent reads

### Requirement: Structured fragment helpers for voice editing
The system SHALL provide pure Kotlin helpers that split note body into numbered paragraphs (and sentences/lines), read by index/range/cursor, move a voice cursor, and apply surgical edits (append, prepend, insert at cursor / after paragraph N / after matching phrase, replace fragment or paragraph N, delete paragraph N), plus search returning snippets with paragraph numbers and character offsets.

#### Scenario: Read paragraph by index
- **WHEN** a note has three paragraphs and the helper is asked for paragraph 2
- **THEN** it returns the second paragraph text and updates cursor position to that paragraph

#### Scenario: Replace paragraph surgically
- **WHEN** replace_paragraph is applied to paragraph 1 with new text
- **THEN** only that paragraph changes and surrounding paragraphs stay intact

#### Scenario: Search returns paragraph numbers
- **WHEN** search finds «бюджет» in paragraph 3 of a note
- **THEN** the match includes paragraph index and character offsets

### Requirement: .txt File export for sharing
The system SHALL write a sanitized `<title>.txt` into an app cache subdirectory (e.g. `cacheDir/shared_notes/`) and expose it via Android `FileProvider` (`content://` URI, `text/plain`, `FLAG_GRANT_READ_URI_PERMISSION`) for `ACTION_SEND` with `EXTRA_STREAM` and fallback `EXTRA_TEXT`.

#### Scenario: Export produces shareable URI
- **WHEN** a note titled «Список» is exported as txt
- **THEN** a `.txt` file is written under the shared_notes cache dir and a content URI can be obtained for sharing

### Requirement: Notes root tab UI with TalkBack
The app SHALL add a root «Заметки» / «Notes» tab with notebook chips, search, compact note rows (title + notebook/snippet/date, share `.txt` + delete), FAB, dedicated editor (title, notebook, body, preserve-original toggle, voice-friendly controls), delete confirmation, and RU+EN TalkBack labels on icon controls.

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a note
- **THEN** a confirmation dialog appears and the note is removed only after confirm

#### Scenario: Compact row shows title and metadata
- **WHEN** a note has a notebook and updated date
- **THEN** line 1 shows the title and line 2 shows compact notebook/snippet/date metadata

#### Scenario: Editor preserves original punctuation toggle
- **WHEN** the user enables «Сохранять оригинальную пунктуацию» and saves
- **THEN** `preserve_original_text` is stored as true on the note

### Requirement: Notes Pure Writer root editor surface
The Notes root tab SHALL open a Pure Writer–style distraction-free editor on Vox `MaterialTheme.colorScheme` only (dark forest-green; never a white writing canvas or blue accent). It SHALL land on the last-opened note, else the most recently updated note in the active notebook filter, else an empty canvas. The body SHALL use generous padding, `bodyLarge` typography, auto-save to `VoxNotesStore`, and `imePadding()`.

#### Scenario: Tab opens into editor
- **WHEN** the user selects the Notes root tab and at least one note exists
- **THEN** the distraction-free editor shows the last-opened or most recently updated note without requiring a separate list screen first

#### Scenario: Empty canvas when no notes
- **WHEN** there are no notes in the active notebook filter
- **THEN** the editor shows an empty canvas with title placeholder and the user can start writing or tap `+` to create a note

### Requirement: Notes Pure Writer floating chrome
The Notes editor SHALL show a minimal top floating bar (drawer pill, centered editable title with placeholder, share `.txt` + overflow for preserve-original toggle, voice fragment prev/next, and delete with mandatory confirmation), a subtle word/cursor-position counter pill, and floating bottom controls above the root bottom-nav pill (notebook picker pill + circular new-note `+`) that tuck or hide while the IME is open.

#### Scenario: Delete requires confirmation
- **WHEN** the user activates Delete on a note (overflow or drawer)
- **THEN** a confirmation dialog appears and the note is removed only after confirm

#### Scenario: Editor preserves original punctuation toggle
- **WHEN** the user enables «Сохранять оригинальную пунктуацию» from the overflow menu
- **THEN** `preserve_original_text` is stored as true on the note via auto-save / update

### Requirement: Notes notebooks bottom sheet
Tapping the notebook pill SHALL open a ModalBottomSheet titled «Блокноты» / «Notebooks» with an All filter, notebook rows (icon, name, Vox `primary` check on the active notebook, note count), and create/rename/delete actions. Notebook delete SHALL require confirmation.

#### Scenario: Notebooks sheet uses Vox primary check
- **WHEN** the user opens «Блокноты» and selects a notebook
- **THEN** the active notebook shows a checkmark tinted with Vox `primary` (not blue) and the editor filters to that notebook

### Requirement: Notes slide-out drawer
Tapping the top-left drawer pill (or swiping from the left edge) SHALL open a ModalNavigationDrawer titled «Заметки (N)» / «Notes (N)» with search, sort (newest/title), note rows (title, ≤2-line preview, updated date + word count), active-note highlight using Vox `surfaceContainerHigh` / `primaryContainer` and a small `primary` indicator, and delete with confirmation.

#### Scenario: Drawer highlights active note
- **WHEN** the notes drawer is open and a note is active in the editor
- **THEN** that row uses a soft Vox surface/primaryContainer tint and a small `primary` indicator

### Requirement: Notes Pure Writer TalkBack semantics
Icon and chrome controls on the Notes Pure Writer surface SHALL expose RU+EN TalkBack `contentDescription` / `stateDescription` for the drawer button, share/overflow, word counter, notebook pill, new-note `+`, notebook rows (selected state and count), and note rows (title, notebook, word count, active state).

#### Scenario: Word counter announces for TalkBack
- **WHEN** TalkBack focuses the word/position counter pill
- **THEN** it announces the current word position and total word count in the active locale

### Requirement: Pure Writer word and cursor helpers
The system SHALL provide a pure Kotlin helper that counts words in note body text and resolves the 1-based word index at a given cursor offset (0 when there are no words), suitable for the editor counter badge (`current/total`).

#### Scenario: Count words and cursor word
- **WHEN** the body is «hello brave world» and the cursor is inside «brave»
- **THEN** total words is 3 and the cursor word index is 2

### Requirement: Notes editor continuity

Vox SHALL keep the selected note and latest draft consistent through screen recreation, rapid switching and save failure.

#### Scenario: The user types in note A then selects B before debounce expires
- **WHEN** the user types in note A then selects B before debounce expires
- **THEN** only A receives the pending text and B retains its own body

#### Scenario: The screen rotates during a failed save
- **WHEN** the screen rotates during a failed save
- **THEN** the draft stays editable, a retry is offered and no duplicate note appears
