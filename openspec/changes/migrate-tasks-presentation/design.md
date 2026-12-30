# Design — Personal task presentation continuity

## Context

Personal tasks have projects, due dates and quick entry that must remain distinct from Plan automation. Recomposition can repeat effects if edits lack a single owner. Related implementation steps 19.

## Goals / Non-Goals

- Goal — Preserve task filters, draft state and single execution of user actions across lifecycle changes.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Move personal task presentation into a feature route and TasksViewModel with immutable state and typed actions. Reuse VoxTasksStore and collect state with lifecycle awareness while keeping focus and keyboard control local.

## Risks / Trade-offs

Conflating scheduled tasks with Plan runs would break existing voice tools. Preserve task IDs, due-time parsing and project semantics.

## Verification

Exercise duplicate submit, project deletion confirmation, RU/EN dates, keyboard overlap and accessible labels. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
