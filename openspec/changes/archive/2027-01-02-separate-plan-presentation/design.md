# Design — Plan presentation consistency

## Context

Plan screens and voice controls share execution state. An independently cached UI status can misrepresent an interrupted or resumed run. Related implementation steps 14, 19.

## Goals / Non-Goals

- Goal — Render authoritative Plan transitions consistently across the list, editor and completed view without replaying commands.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Introduce PlanViewModel and lifecycle-aware routes consuming the execution and repository contracts. Send resume, pause and confirmed deletion through ID-based use cases and derive counts from the same state.

## Risks / Trade-offs

An event can arrive during confirmation. Recheck identity before deletion and preserve the existing active-run cancellation and overlay cleanup sequence.

## Verification

Verify list filtering, completed count, stale dialog rejection, recreation and repeated resume using a fake execution owner. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
