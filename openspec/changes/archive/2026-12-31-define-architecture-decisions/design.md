# Design — Reviewable architecture decisions

## Context

AGENTS.md records product safeguards while the module map omits core-data. Contributors lack a shared rule for placing new policy and state. Can be reviewed independently.

## Goals / Non-Goals

- Goal — Provide a versioned decision index that distinguishes current dependencies from proposed boundaries and links each rule to its verification.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Create ADRs under docs/architecture for feature ownership, Clean Architecture Lite, MVVM/UDF, tactical DDD, DI scopes and coroutine safety. Link them from AGENTS.md and OpenSpec project context with status, alternatives, consequences and supersession links.

## Risks / Trade-offs

Target diagrams can be mistaken for implemented modules. Label each transition explicitly and retain historical decisions when replacing them.

## Verification

Trace a Plan action and an accessibility service through the documented current and target graphs and check all relative links. Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
