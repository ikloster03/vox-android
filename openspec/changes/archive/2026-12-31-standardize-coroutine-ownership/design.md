# Design — Owned asynchronous work

## Context

Session, screen and process lifetimes overlap in VoxApp and AgentSessionController. A callback can outlive the UI that initiated it. Related implementation steps 10.

## Goals / Non-Goals

- Goal — Cancel work with its owning lifetime and prevent stale callbacks from mutating a replacement session.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Inject dispatcher providers and assign screen, service, session and application jobs to explicit owners. Propagate CancellationException and isolate durable commits from short-lived collectors.

## Risks / Trade-offs

Cancelling an activity must not abort service-owned execution. Tie cleanup to session identity and allow only documented process-level work to survive.

## Verification

Advance virtual time through cancellation, rotation and concurrent close events and assert no orphan child jobs. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
