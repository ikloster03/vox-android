# Tasks — Nota voice editing

## 1. Command language and selection

- [ ] 1.1 Model the document snapshot, cursor, focus and host capabilities. Test a note with metadata and a plain field without it.
- [ ] 1.2 Implement the strict text index. Test CRLF offsets, single line breaks, punctuation runs, combining marks, emoji and whitespace against §3 while keeping existing fragment tests green.
- [ ] 1.3 Parse the Russian §8 grammar and literal slots. Test inflection, repeated «на», incomplete input and command words inside dictation.
- [ ] 1.4 Resolve names, echoes, state anchors and §7 modifiers. Test expansion, lost anchors, range rejection, list order and the fallback for «про».
- [ ] 1.5 Plan §5 operations against one snapshot. Assert exact content and cursor after each action, including split, merge, self-move refusal and disjoint deletion.

## 2. Dialogue, consent and history

- [ ] 2.1 Implement the question states and candidate selection. Test 0, 1, 2, 4 and 5 results, refinement and selection without consent.
- [ ] 2.2 Generate localized previews from the edit plan and guard approval by request and revision. Test refusal, unclear answers, timeout, interruption, concurrent replies and stale previews with a fake clock.
- [ ] 2.3 Implement session undo and redo. Test consecutive undos, pending «верни», branch invalidation, failed writes and restoration of cursor and focus.

## 3. Vox Notes first

- [ ] 3.1 Add exact notebook-scoped resolution and conditional batch writes to both note stores. Test duplicate titles, same-time conflicts, rollback on second-write failure and one publication per successful transfer.
- [ ] 3.2 Synchronize the editor buffer, delayed saves, selection and store revisions. Test typing immediately before review and reopening after the old save deadline.
- [ ] 3.3 Add editor entry, mode announcement, command and dictation controls with RU/EN resources. Verify blank-note creation, literal dictation, title undo, preserve-original behavior and existing delete confirmation.
- [ ] 3.4 Route active input locally and gate external speech providers. Test denied consent, engine fallback, TTS echo, late callbacks, close and background. Assert no private text reaches diagnostics, chat memory or recipes.
- [ ] 3.5 Replay the complete draft §12 «Сервер» / «Покупки» session with deterministic fake speech. Check refusal, deletion, undo, ambiguity, transfer, undo and redo against both stored bodies.
- [ ] 3.6 Document how to enter and leave Nota, what is retained and how to use headphones in both READMEs. Verify the examples and TalkBack focus on a device before enabling external access.

## 4. External field adapter

- [ ] 4.1 Bind an explicitly selected field and derive supported operations. Test secure, incomplete, duplicate, read-only and replaced targets with fake hosts.
- [ ] 4.2 Implement guarded replacement and verified readback where available. Test changed focus, failed selection, host truncation and conflicting undo. Assert zero submit, send or clipboard actions.
- [ ] 4.3 Document supported actions and limitations in both languages. Verify an unsent draft and a read-only field on device, recording which operations were actually available.

## 5. Integration checks

- [ ] 5.1 Run `./gradlew lintDebug testDebugUnitTest assembleDebug` and `./gradlew releaseE2eSmokeTest` twice. Confirm ordinary assistant confirmations, note routing and messaging still pass.
- [ ] 5.2 Record the device checklist for Xiaomi 17 / Android 16 / HyperOS / TalkBack, including interrupted speech, manual editing during review and field switching. Document gaps and disable unsafe operations.
