# Proposal — Notes editor continuity

## Why

NotesScreen owns debounce, persistence and selection in Compose state. Disposing the editor can interrupt a pending save.

## What Changes

- Keep the selected note and latest draft consistent through screen recreation, rapid switching and save failure.
- Test virtual-time debounce, switching, retry, notebook filters, confirmed deletion and TalkBack focus in the writer UI.

## Capabilities

### New Capabilities

- `offline-notes` — Keep the selected note and latest draft consistent through screen recreation, rapid switching and save failure.

### Modified Capabilities



## Impact

Roadmap 19/24. Related implementation steps 10, 17. Extract :feature-notes with a route, NotesViewModel, immutable UiState, actions and lifecycle-aware collection. Serialize per-note revisions in the owner and retain compact selection state while keeping durable text in storage.
