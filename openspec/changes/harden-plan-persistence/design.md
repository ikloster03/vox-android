# Design — Durable Plan writes

## Context

PlanRepository publishes changes before overwriting JSON and maps decoding failure to an empty plan. A failed save can therefore hide previously committed tasks. Can be reviewed independently.

## Goals / Non-Goals

- Goal — Keep the last committed Plan snapshot recoverable across write failures and corrupted input.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Stage each mutation under the repository lock, atomically replace the JSON file with backup recovery and publish only after commit. Keep existing IDs and serialized fields.

## Risks / Trade-offs

An unreadable backup must not trigger an empty overwrite. Preserve both files for recovery and surface an error without logging task content.

## Verification

Inject short writes, malformed primary and backup, missing first-run file and restart after successful replacement. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
