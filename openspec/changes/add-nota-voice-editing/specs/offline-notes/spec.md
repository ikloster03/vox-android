## Purpose

Store notes and notebooks locally in Vox and let users edit the same saved content by touch, keyboard and voice.

## ADDED Requirements

### Requirement: Nota in the built-in editor

Vox SHALL offer explicit Nota entry and exit in the Notes editor with accessible command and dictation controls and an announced mode. A session binds to the selected Vox note and notebook, independent of the external Notes default. The user SHALL be able to open a notebook, create an empty note and dictate its initial body. Existing assistant requests outside Nota retain normal routing.

#### Scenario: First dictation
- **WHEN** a user opens «Дом», creates a blank Vox note and dictates «Купить молоко!» in Nota
- **THEN** the editor and local store show one note in «Дом» with that exact body and «последнее» resolves to it without screen automation or a network dependency

#### Scenario: Change language
- **WHEN** the effective Vox language is English
- **THEN** English labels explain that Nota commands require Russian, and ordinary editing and the selected app language remain available

### Requirement: Named documents and titles

Vox SHALL resolve notebook names among accessible notebooks and note names within the current notebook by full case-insensitive name. Repeated titles require the same clarification as repeated passages. Reading or navigating to another note activates it. «озаглавь» changes only the named or current note's title and reads it back. Body operations SHALL exclude titles and never delete note or notebook records.

#### Scenario: Duplicate destination
- **WHEN** «скопируй первый абзац в заметку “Дом”» matches two notes in the current notebook
- **THEN** Vox asks which note with distinguishing excerpts and appends only to the selected note, preserving the source

#### Scenario: Rename without rewriting
- **WHEN** the user says «озаглавь заметку» and answers the title prompt with «Планы на май»
- **THEN** Vox speaks «Планы на май», keeps the body, notebook and preserve-original setting, and allows undo of the title

#### Scenario: Delete all body text
- **WHEN** a user confirms deletion of the only paragraph
- **THEN** the empty note remains editable under the same title and ID, and removing the note itself still requires the separate delete confirmation

### Requirement: Voice and manual edits share one current version

Vox SHALL resolve Nota commands against the latest editor text including unsaved typing, preserve literal wording and punctuation, and update the displayed text, selection and stored note together on commit. A stale auto-save SHALL never overwrite a voice edit. Any intervening writer invalidates affected pending selections and previews. Undo and redo SHALL refuse to overwrite unrelated changes.

#### Scenario: Typing before a delayed save
- **WHEN** the user types «на завтра» and immediately requests «замени где “на завтра” на “на пятницу”»
- **THEN** the preview includes the typed words, and after confirmation both the editor and reopened note retain «на пятницу» even after the old save deadline

#### Scenario: Manual edit after preview
- **WHEN** the user changes the body while a deletion preview is pending and then says «да»
- **THEN** Vox preserves the manual change and requires fresh resolution and preview before deletion

### Requirement: Atomic transfers across Vox notes

Vox SHALL resolve «в заметку» to the end of an existing destination, keeping paragraph boundaries. A move requires before-and-after audio for both notes and one consent. Vox SHALL validate both versions and persist the entire move, undo or redo atomically. Success requires evidence of the expected content of both notes from this operation. An unsuccessful write SHALL leave both notes and history unchanged.

#### Scenario: Nota draft §12 transfer
- **GIVEN** «Сервер» contains «Проверить железо.», «Обновить систему.» and «Купить железо. Хватит одного диска.» in separate paragraphs and «Покупки» is empty
- **WHEN** the user says «перенеси абзац где “железо” в заметку “Покупки”» and chooses «первый»
- **THEN** Vox previews «Обновить систему.» as the new start of «Сервер» and «Проверить железо.» as the first text in «Покупки»
- **AND** after «подтверждаю» one «верни» restores both original notes and «повтори» transfers only that paragraph again

#### Scenario: Second write fails
- **WHEN** saving the destination fails after the source write starts
- **THEN** the source remains intact, the destination is unchanged, and Vox reports failure without adding an undo entry

#### Scenario: Concurrent destination edit
- **WHEN** a second editor adds text to «Покупки» before confirmation
- **THEN** the old approval cannot remove the source or overwrite the new destination text
