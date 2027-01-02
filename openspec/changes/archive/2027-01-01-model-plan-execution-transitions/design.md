# Design — Legal Plan execution transitions

## Context

PlanRepository, session callbacks and ActionTransparencyCoordinator can independently decide completion. Concurrent terminal events can disagree. Related implementation steps 03–05, 12.

## Goals / Non-Goals

- Goal — Enforce one legal transition per run event and preserve stable Plan identity across pause, restart and resume.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Model a pure transition table over existing persisted statuses plus transient confirmation state and run identity. Apply verified outcomes atomically and map interrupted or recoverable failures to PAUSED with the last completed step.

## Risks / Trade-offs

New serialized states could break older installations. Keep transient states outside JSON and reject stale callbacks after cancellation or resume.

## Verification

Enumerate legal and forbidden transitions, competing terminal events, old JSON and repeated restart fixtures. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
