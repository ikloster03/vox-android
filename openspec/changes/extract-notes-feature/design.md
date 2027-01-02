# Design — Notes editor continuity

## Context

NotesScreen owns debounce, persistence and selection in Compose state. Disposing the editor can interrupt a pending save. Related implementation steps 10, 17.

## Goals / Non-Goals

- Goal — Keep the selected note and latest draft consistent through screen recreation, rapid switching and save failure.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Extract :feature-notes with a route, NotesViewModel, immutable UiState, actions and lifecycle-aware collection. Serialize per-note revisions in the owner and retain compact selection state while keeping durable text in storage.

## Risks / Trade-offs

A delayed autosave can overwrite the next note. Bind writes to the original ID and revision and retain failed drafts for retry.

## Verification

Test virtual-time debounce, switching, retry, notebook filters, confirmed deletion and TalkBack focus in the writer UI. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
