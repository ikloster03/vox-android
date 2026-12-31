## ADDED Requirements

### Requirement: Native offline Vox notes tools with voice cursor
When Notes default is Vox (or the user targets built-in notes), the agent SHALL use `vox_notes_create|list|open|read|navigate|search|edit|delete|notebooks|share` against local SQLite without UI automation or MCP. A per-session voice cursor SHALL track the active note and current paragraph/fragment index for read/navigate/edit flows.

#### Scenario: Create note offline by voice
- **WHEN** the user says to create a note and Notes default is Vox
- **THEN** the agent calls `vox_notes_create` and the note appears in the local store as the active voice note

#### Scenario: Read and navigate fragments
- **WHEN** the user asks to read the next paragraph
- **THEN** the agent calls `vox_notes_read` or `vox_notes_navigate` and the voice cursor advances

#### Scenario: Surgical edit at paragraph
- **WHEN** the user asks to replace paragraph 2
- **THEN** the agent calls `vox_notes_edit` with `replace_paragraph` and only that paragraph changes

#### Scenario: Delete requires spoken confirmation
- **WHEN** the model calls `vox_notes_delete`
- **THEN** ConfirmationGuard awaits user confirmation before executing the delete

#### Scenario: Notebook delete requires confirmation
- **WHEN** the model calls `vox_notes_notebooks` with `action=delete`
- **THEN** ConfirmationGuard awaits confirmation before deleting the notebook

#### Scenario: Prompts prefer vox_notes when default is Vox
- **WHEN** system prompts are built and Notes default is Vox
- **THEN** RU and EN prompts instruct the model to use `vox_notes_*` offline instead of opening an external notes app or using MCP for ordinary note CRUD

#### Scenario: Preserve original punctuation on request
- **WHEN** `preserve_original_text` is true or the user asks to keep exact wording/punctuation
- **THEN** RU/EN prompts instruct the model to store dictated text verbatim without rewriting spelling or punctuation

#### Scenario: Ask permission before spelling fixes
- **WHEN** the user asks to check or fix spelling/punctuation/grammar
- **THEN** RU/EN prompts instruct the model to propose the corrected text and ask for permission before applying the edit

#### Scenario: Share opens send sheet without fake delivery
- **WHEN** `vox_notes_share` exports a `.txt` file or plain text
- **THEN** the tool opens messenger/mail/`ACTION_SEND` and MUST NOT claim the message was delivered
