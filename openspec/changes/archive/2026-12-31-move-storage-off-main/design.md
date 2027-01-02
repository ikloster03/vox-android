# Design — Main-safe local storage

## Context

VoxApp constructs eager stores during startup and NotesScreen calls synchronous SQLite writes after a debounce. Either path can block interaction. Can be reviewed independently.

## Goals / Non-Goals

- Goal — Keep startup and editing responsive during local reads and writes while exposing loading, durable success and recoverable failure.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Move SQLite and file work behind main-safe suspend APIs with an injected I/O dispatcher and serialize conflicting writes. Replace eager startup reads with explicit loading and enable debug StrictMode for disk access.

## Risks / Trade-offs

Asynchronous completion may overwrite a newer draft. Preserve revision order and clear dirty state only after its matching commit.

## Verification

Exercise Notes, Tasks and Plan with slow and failing storage and inspect debug StrictMode during cold startup and editing. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
