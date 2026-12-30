# Design — Stable Plan mutation targets

## Context

PlanRepository.findIndexLocked picks the first title or detail substring. A spoken label may match multiple tasks or resolve differently by the time the user agrees. Related implementation steps 01, 04.

## Goals / Non-Goals

- Goal — Bind Plan edits and deletion to a uniquely selected task and confirm deletion against that identity.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Separate read-only fuzzy search from mutation resolution. Resolve ID or unique title before prompting and carry the selected ID and displayed summary through execution.

## Risks / Trade-offs

A concurrent rename or removal makes consent stale. Request fresh selection before changing a different or materially altered target.

## Verification

Test duplicate titles, partial details, exact IDs, stale confirmation and active-run deletion through voice and UI. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
