# Proposal — Main-safe local storage

## Why

VoxApp constructs eager stores during startup and NotesScreen calls synchronous SQLite writes after a debounce. Either path can block interaction.

## What Changes

- Keep startup and editing responsive during local reads and writes while exposing loading, durable success and recoverable failure.
- Exercise Notes, Tasks and Plan with slow and failing storage and inspect debug StrictMode during cold startup and editing.

## Capabilities

### New Capabilities

- `storage-responsiveness` — Keep startup and editing responsive during local reads and writes while exposing loading, durable success and recoverable failure.

### Modified Capabilities



## Impact

Roadmap 10/24. Can be reviewed independently. Move SQLite and file work behind main-safe suspend APIs with an injected I/O dispatcher and serialize conflicting writes. Replace eager startup reads with explicit loading and enable debug StrictMode for disk access.
