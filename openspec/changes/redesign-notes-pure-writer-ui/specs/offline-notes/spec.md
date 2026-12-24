## ADDED Requirements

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
