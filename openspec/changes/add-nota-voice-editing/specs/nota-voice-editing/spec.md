## Purpose

Let a listener find, review and change short passages by ear in a bound document using the Russian language of draft-nota-01.

## ADDED Requirements

### Requirement: Explicit command and dictation modes

Inside an active Nota session Vox SHALL parse only command-button input or speech prefixed by `команда` as a command under draft-nota-01 §8. Other input answers the outstanding question or, when idle, dictates literal text at the cursor. An invalid command SHALL report the problem without writing text, executing assistant tools or falling through to dictation.

#### Scenario: Command words inside dictation
- **WHEN** the user dictates «удали всё» without a trigger and no question is open
- **THEN** Vox inserts those words and leaves the existing text intact

#### Scenario: History command while waiting
- **WHEN** the user says «команда верни» during a question
- **THEN** Vox cancels the question and attempts undo instead of taking «верни» as a reply

### Requirement: Literal spans survive parsing

Vox SHALL normalize inflected command terms and ignore punctuation between them while preserving literals verbatim. It SHALL take the replacement after the separating «на» and the insertion or title after its target. Missing or ambiguous boundaries require separate prompts before any edit.

#### Scenario: Repeated preposition
- **WHEN** the command is «замени где “на завтра” на “на пятницу”»
- **THEN** the preview replaces «на завтра» with «на пятницу» including both literal prepositions

#### Scenario: Missing insertion text
- **WHEN** «вставь после первого слова» is followed by the answer «удали всё»
- **THEN** Vox inserts the literal answer after the first word and reads it back

### Requirement: Addressable units retain source boundaries

Vox SHALL group consecutive nonblank lines into paragraphs separated by blank lines. Sentences end after runs of `.`, `!`, `?`, `…` or at paragraph end, excluding empty sentences. Words are maximal runs of letters or digits with attached combining marks. Symbols are extended grapheme clusters (UAX #29), including spaces and punctuation. Edits SHALL preserve untouched source text.

#### Scenario: Line breaks and punctuation
- **WHEN** the body is `Да?!Нет.\r\nЕщё…\r\n\r\nФинал`
- **THEN** Vox finds two paragraphs and three sentences in the first, with «Нет.» as its second sentence

#### Scenario: One spoken symbol
- **WHEN** the user targets the first symbol of «👩‍💻 дома»
- **THEN** Vox selects the entire emoji and leaves the space as the second symbol

### Requirement: Positions and compound selections

Vox SHALL resolve §7 modifiers against one pre-edit snapshot. A bare scope selects the current unit. Ordinals count from one within the cursor's parent, including last and penultimate from the end. Symbols count within the sentence. Relative steps never wrap. Counts include the current unit unless directed. Ranges are forward and inclusive. Lists and ranges require distinct, disjoint peers in one parent. Invalid selections SHALL fail in full without moving the cursor.

#### Scenario: Count backward
- **WHEN** the cursor is in sentence three and the command is «прочитай два предложения назад»
- **THEN** Vox reads sentences one and two in that order

#### Scenario: End outside the note
- **WHEN** «прочитай абзацы два по четыре» addresses a three-paragraph note
- **THEN** Vox reports the missing fourth paragraph and reads no partial range

#### Scenario: Disjoint deletion
- **WHEN** the user confirms deletion of «первое и третье предложение»
- **THEN** both disappear in one edit and the second remains

### Requirement: Independent state anchors

Vox SHALL keep «это» (last spoken document fragment), «последнее» (last saved dictation) and «то что я изменил» (last edit result) distinct. Prompts and previews SHALL leave them intact. A missing or lost reference requires an explanation without substituting a nearby fragment.

#### Scenario: Read after dictation
- **WHEN** a user dictates a sentence, reads a different paragraph and then hears a replacement preview
- **THEN** «это» still identifies that paragraph and «последнее» the dictated sentence

#### Scenario: Deleted referent
- **WHEN** a deletion leaves no result fragment and the user asks «прочитай то что я изменил»
- **THEN** Vox explains the deletion and reads no neighboring text

### Requirement: Unique targets before action

For reading and editing Vox SHALL resolve each source, destination and split point before acting. Echo search matches literal phrases in the current document ignoring case but retaining word forms. Expansion selects the smallest enclosing requested unit per match. Vox SHALL deduplicate identical final spans, never select by proximity, and preserve text and cursor until resolution succeeds.

#### Scenario: No match
- **WHEN** «где “железо”» is sought in «О железе»
- **THEN** Vox reports no match without appending or replacing anything

#### Scenario: Unique after expansion
- **WHEN** both occurrences of «молоко» are in one paragraph
- **THEN** «абзац где “молоко”» identifies one paragraph while «где “молоко”» still has two candidates

#### Scenario: Two to four candidates
- **WHEN** two to four distinct candidates remain
- **THEN** Vox numbers short distinguishing excerpts in document order and accepts a number or a refinement restricted to these choices
- **AND** resolving a choice authorizes no pending edit

#### Scenario: More than four candidates
- **WHEN** five paragraphs match
- **THEN** Vox says there are five and asks for a narrower scope or longer phrase

#### Scenario: Optional semantic anchor
- **WHEN** the user requests «абзац про “настройку сервера”»
- **THEN** Vox offers phrase or position search if semantic search is unavailable
- **AND** if supported, even a sole semantic candidate requires spoken context and explicit selection before any action or edit preview

### Requirement: Action effects and cursor

Vox SHALL support the §5 actions within host capabilities. Only «прочитай», «перейди к» and «удали» accept lists. Other text edits require a continuous selection. Reading leaves the cursor at the end of the last unit read, navigation at the start of the target with a spoken position, and edits at the end of the result or start of a deletion. Lists use the last affected span in text order. Incompatible arguments SHALL change nothing.

#### Scenario: Read then address a sentence
- **WHEN** reading ends on the last sentence of paragraph three and the user asks for «второе предложение»
- **THEN** the sentence is resolved inside paragraph three

#### Scenario: Split and merge
- **WHEN** «разбей третий абзац после первого предложения» yields two nonempty parts
- **THEN** Vox splits there and reads both parts, while a split at the end is rejected
- **AND** «объедини третий абзац» previews joining it with its right neighbor using one space and reads the result after confirmation

#### Scenario: Place a copy or move
- **WHEN** «скопируй» or «перенеси» specifies «до» or «после» one target
- **THEN** Vox inserts at that original boundary preserving paragraph separation, removes the source only for a move and names the destination
- **AND** a move into its own source is refused

### Requirement: Spoken review and one-use consent

Before deletion, replacement, paragraph merge or a move between notes Vox SHALL name the location and play the original and proposed text with audible context for each affected passage. Only a whole «да» or «подтверждаю» in answer to the current completed preview authorizes one commit. Negation takes precedence. Refusal, cancellation and timeout discard the proposal. Other actions need no edit preview unless a stricter host safeguard applies.

#### Scenario: Selection precedes preview
- **WHEN** the user selects «первый» for an ambiguous paragraph deletion
- **THEN** Vox plays the paragraph and what remains around the gap and waits for separate confirmation
- **AND** on confirmation Vox deletes that paragraph once and reports what was removed

#### Scenario: Replacement feedback
- **WHEN** the user confirms a replacement of «на завтра» with «на пятницу»
- **THEN** Vox applies the reviewed replacement, speaks both the old and new wording and leaves the cursor after «на пятницу»

#### Scenario: Mixed or expired answers
- **WHEN** Vox hears «не подтверждаю», «да нет», «да, конечно» or a delayed «да» after timeout
- **THEN** none authorizes a write and an expired or refused proposal cannot be revived

#### Scenario: Stale or duplicate confirmation
- **WHEN** the text changes after preview or two answers race for one proposal
- **THEN** changed text requires fresh resolution and review, and an unchanged proposal can commit at most once

### Requirement: Atomic session history

Vox SHALL retain each committed edit as one reversible change through session end. «верни» cancels a pending proposal and undoes the last committed edit including text, cursor and focus. «повтори» replays the saved edit without reparsing. Both SHALL announce the outcome. A new committed edit clears redo. Reads, questions, refusals and failed edits SHALL create no history.

#### Scenario: Branching after undo
- **WHEN** a user undoes an insertion, reads a sentence and commits a different insertion
- **THEN** «повтори» reports empty redo history and leaves the new text intact

#### Scenario: Undo during another preview
- **WHEN** the user invokes «верни» while reviewing a deletion after a committed replacement
- **THEN** Vox discards the deletion and restores the text, cursor and focus from before the replacement
- **AND** «повтори» replays only the replacement

#### Scenario: No prior edit
- **WHEN** the user invokes «верни» during the first preview
- **THEN** Vox drops the preview, reports empty undo history and leaves the document intact

### Requirement: Private and accessible speech

Vox SHALL require consent before sending audio or document text to an external service. It SHALL keep editing history in session memory, exclude private text from diagnostics and agent memory, and explain retention and headphone use. TalkBack-accessible input SHALL stop on close, background or typing. Synthesized speech, partial results and stale callbacks SHALL never trigger edits or consent.

#### Scenario: No external consent
- **WHEN** external recognition or synthesis could transmit content without permission
- **THEN** Vox uses a permitted local path or explains why speech is unavailable before sending any data

#### Scenario: Interrupted preview
- **WHEN** Vox speaks a note containing «да» and the assistant is closed mid-preview
- **THEN** playback cannot approve the edit, recording stops, the pending request expires and a late recognition result is ignored
