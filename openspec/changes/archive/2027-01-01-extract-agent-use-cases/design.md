# Design — Stable tool dispatch contracts

## Context

Tools.kt combines unrelated registrations and AgentOrchestrator coordinates provider calls, safety and execution. Splitting them risks changing the wire contract. Related implementation steps 03, 15.

## Goals / Non-Goals

- Goal — Preserve public tool schemas, authorization, execution budgets and result semantics across independently registered tool groups.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Extract messaging, navigation, accessibility and Plan registrations behind a registry that rejects duplicate names. Separate turn planning, guarded invocation and outcome mapping while keeping the existing orchestrator facade.

## Risks / Trade-offs

Changing registration order or schema defaults can affect local models. Snapshot descriptors and compare replayed tool traces including fallback paths.

## Verification

Replay success, corrective retry, provider fallback, step exhaustion and cancellation with deterministic mocks. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
