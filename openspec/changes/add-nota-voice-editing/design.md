# Design — Nota in the Vox editor

## Context

The [proposal](proposal.md) targets the experimental [draft-nota-01](https://github.com/ikloster03/rfc-vui-nota/blob/380ef68fa1382df3822625015c233f1127ee34c7/draft-nota-01.ru.md). Two in-flight changes already describe shipped building blocks, [local notes](../add-offline-sqlite-notes/specs/offline-notes/spec.md) and the [editor](../redesign-notes-pure-writer-ui/specs/offline-notes/spec.md).

- `NoteFragmentHelper` can split on a single newline, clamp movement, choose the first phrase or append on a miss. Existing tests depend on some of this behavior. Nota needs precise source spans and explicit failures.
- `NotesScreen` holds a dirty buffer, delays saves by 450 ms and loads by note ID. A store update under the same ID can leave the editor showing older text.
- `VoxNotesStore.findNoteByTitle` can return a recent partial match. Two separate `updateNote` calls publish separate states. Neither behavior is safe for a spoken transfer.

## Goals / Non-Goals

Make every decision audible and every committed edit reversible for the session. Keep the same target and consent rules across hosts. Support short plain-text notes first. Rich text, collaborative editing, English command grammar, cloud semantic search, automated sending and persistent undo logs are outside this change.

## Decisions

### Bind an editor session before interpreting speech

Expose Nota in the Notes editor, including the empty canvas. Use the existing notebook picker and new-note action for setup. Announce the active note and mode. With Russian selected, the command control captures a command and the dictation control supports the spoken prefix. Each capture requires explicit activation. Localize controls and hints in both app languages. Explain the language requirement in English without silently switching recognizers.

Route captured input to a local dialogue before recipe matching, chat history or ReAct. A generic model turn could execute dictated verbs, send private text away or accept broader synonyms for consent. Keep general assistant routing and sensitive-tool gates outside this mode. Stop, close, loss of foreground or language change invalidates pending input. Ending the session clears private buffers and history.

| State | Accepted input | Next step |
| --- | --- | --- |
| Ready | Triggered command or literal dictation | Parse, resolve or plan insertion |
| Waiting for text | Literal answer, including words that sound like commands | Fill the missing slot and resolve |
| Choosing a target | Number or refinement over the current candidates | Resolve remaining arguments, then evaluate the preview rule |
| Reviewing an edit | Whole assent after playback, refusal or unclear answer | Consume once, discard or ask again without committing |
| Applying | No further input for this request | Verify, record the result and announce it |

A new explicit command supersedes any outstanding question. «верни» also rolls back the latest committed edit. Keep a request ID, session generation and snapshot identities with every question. Atomically consume a matching approval before writing. Do not feed candidate numbers into a yes/no prompt. Use a finite, cancellable response timer starting after playback. On interrupted or incomplete playback, replay the full preview before accepting consent. Stop STT before TTS and reject stale callbacks. Keep the editor's reading position independent of TalkBack accessibility focus.

### Separate parsing, resolution and editing

Use pure Kotlin for the §8 grammar, source index, resolution and edit planning. Host adapters supply identity, version, original text, selection, optional title and supported operations. A plan describes affected source ranges, proposed changes, cursor and focus before and after, and the audio needed for review. Build the preview and commit from the same plan.

Preserve a map to original UTF-16 offsets when comparing case-insensitively or scanning CRLF. Use half-open ranges aligned to grapheme boundaries. A cursor at the end of reading retains the last unit's identity. Resolve all arguments on the same snapshot, group expanded hits, then apply disjoint patches from right to left. Preserve separators outside the edit. For a paragraph removal include its following separator if available, otherwise the preceding one. For a split insert a blank line using the surrounding line-ending style. Remap surviving anchors after edits and invalidate deleted spans.

Keep legacy fragment helpers available to existing callers. Use the strict index for the editor's Nota navigation, selection and position feedback so the user hears the same numbering while editing. For «про» offer literal or positional search in the first release.

### Make the editor and store agree

Serialize manual saves and voice operations per note. Before taking a snapshot, cancel obsolete save jobs and flush dirty text against its loaded version. On conflict preserve the draft and ask the user to reconcile it. Resolve exact names over all candidates in the active notebook, including the unassigned group for unfiled notes. Bind the resulting IDs, never the displayed titles alone.

Extend the store with one conditional batch operation, mirrored in the in-memory implementation. Inside a SQLite transaction compare each expected row (ID, text, title, notebook, preservation flag and update time), write all patches and verify the resulting rows and current action timestamps. Time alone cannot distinguish same-millisecond edits. Roll back on mismatch or failure. Publish one refreshed state after commit. Refresh the active editor even when the ID is unchanged and reject delayed saves from older buffer generations.

Keep one in-memory undo stack and one redo stack for the session. Store inverse and forward patches, their expected content and both navigation states. A move has two rows in one entry. Use the same conditional batch for undo and redo, refreshing expected revisions after each success so consecutive undos work. A conflicting user edit blocks stale replay. Preserve prior entries on failure. Redo replays only the previously authorized change on its expected input.

### Limit external editing to provable capabilities

Use an optional adapter in `:feature-a11y` or a cooperating host integration. Bind to the user-selected application window and field, excluding Vox overlays, SystemUI and the IME. Check protection and sensitivity before consuming text. A distilled screen excerpt or transient node ID cannot identify a document. Require a complete plain value and stable field identity even for reading. Limit navigation to fields that expose and verify selection.

Android accessibility alone does not guarantee atomic compare-and-set. A generic `ACTION_SET_TEXT` success flag cannot prove safe replacement. Enable writes only where the adapter can guard the expected version, preserve text and selection and verify the result. Otherwise allow supported reads or decline. Re-read the same field after each write. On uncertainty stop without replay or compensating writes. Never use clipboard, screenshots, coordinate taps or a Send action as recovery.

## Risks / Trade-offs

- Speech services can process private content remotely. Require prior consent per external route, including fallback engines. Prefer local processing and keep content out of logs, prompts, recipes and durable memory. Sanitize spoken feedback without changing stored literals.
- A long preview can obscure the difference. Speak only enough surrounding text to distinguish each change and both sides of a transfer. If a safe preview cannot communicate the change, decline it.
- Some apps will only support reading. Validate each capability independently and describe the actual limitation to the listener.

## Migration Plan

Ship the local editor path first behind explicit entry, using existing note rows without rewriting stored text. Verify the §12 session on device before enabling any external adapter. Enable supported external operations separately. Roll back by disabling entry and ending active sessions. Committed edits remain ordinary Vox notes, readable by the previous editor.
