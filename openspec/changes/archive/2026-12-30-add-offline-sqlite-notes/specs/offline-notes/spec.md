## ADDED Requirements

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
