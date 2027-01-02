## Purpose

Reuse Nota in other Android apps while limiting each session to a plain-text field the user explicitly chose.

## ADDED Requirements

### Requirement: Explicit external target

Vox SHALL bind an external session only on request to one uniquely identified foreground application field. Vox SHALL reject protected, password, payment, authentication, masked, truncated or ambiguous fields before speaking, retaining or changing their content. A change of app, window or target field SHALL invalidate pending input and prevent history from following focus.

#### Scenario: Focus changes during review
- **WHEN** a user previews an edit in one draft and switches to a second draft with the same label
- **THEN** a late «да» changes neither draft and the new field requires explicit selection

#### Scenario: Sensitive or incomplete field
- **WHEN** a password field or a field exposing only a visible excerpt is selected
- **THEN** Vox announces the limitation without reading the value, taking a screenshot or modifying the field

### Requirement: Actions depend on field capabilities

Vox SHALL offer only operations supported by the bound field. A complete readable plain-text value allows spoken reading. Moving the caret requires reliable selection support. Editing requires a stable target, current full text, safe replacement, result verification and reversible changes. Notebook, title and cross-document actions SHALL remain unavailable. Vox SHALL never send, submit, publish or switch apps as an editing fallback.

#### Scenario: Readable but unsafe to edit
- **WHEN** a host exposes full plain text but cannot safely replace it
- **THEN** «прочитай первое предложение» works and «замени первое слово на “Дом”» explains the limitation without attempting a write

#### Scenario: Unsupported operation in a mail draft
- **WHEN** the user asks «перенеси первый абзац в заметку “Дом”»
- **THEN** Vox leaves the draft and Vox Notes unchanged and explains that this field supports only local operations

### Requirement: Verified in-place changes

Vox SHALL apply the same Nota targeting, consent and history rules as in Vox Notes. For edits, undo and redo Vox SHALL recheck the same field and expected contents before writing and verify the resulting value and required selection by fresh readback. A mismatch or missing evidence SHALL stop the operation, report uncertainty and block automatic retries or blind restoration.

#### Scenario: Edit an unsent message
- **WHEN** a supported composer contains «Встреча на завтра» and the user confirms «замени где “на завтра” на “на пятницу”»
- **THEN** Vox reports the replacement only after verifying «Встреча на пятницу» in that composer
- **AND** «верни» restores «Встреча на завтра» if unchanged, leaving the message unsent throughout

#### Scenario: Host reports success but changes the result
- **WHEN** the host accepts an edit but returns truncated text on readback
- **THEN** Vox reports that the result could not be verified and records no success or undo entry

#### Scenario: User types before undo
- **WHEN** the user changes the field manually after a verified edit and requests undo
- **THEN** Vox explains the conflict without overwriting the user's typing
