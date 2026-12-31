---
id: ADR-0003
title: MVVM / unidirectional data flow
status: Accepted
date: 2026-12-31
supersedes: null
superseded_by: null
fitness_checks:
  - id: DetektComplexityRatchet
    status: planned
    source: openspec/changes/add-kotlin-quality-baselines (PR #90)
  - id: KtlintFormatGate
    status: planned
    source: openspec/changes/add-kotlin-quality-baselines (PR #90)
  - id: KonsistLayerDependencyDirection
    status: planned
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
---

# ADR-0003: MVVM / unidirectional data flow

## Status

Accepted

## Context

Compose UI is the presentation toolkit. There is **no** widespread
`androidx.lifecycle.ViewModel` usage today: session and overlay state live in
`AssistRuntime`, `AgentSessionController`, `ActionTransparencyCoordinator`, and
screen-local Compose state. Large orchestration classes already exist; style
ratchets arrive in PR #90.

## Decision

1. **UDF is mandatory for UI state:** events in → reduce/update model → state out
   → Compose collects/renders. Side effects (STT, TTS, a11y clicks, LLM) leave
   through explicit controllers/use-cases, not from random Composables.
2. **MVVM is the TARGET presentation pattern** for new screens that need retained
   state across config changes: a ViewModel (or equivalent retained holder)
   exposes immutable UI state and accepts intents. Existing runtime singletons
   remain until migrated; do not wrap every screen overnight.
3. **Screens do not own product invariants.** Confirmation, mic lifecycle, Plan
   status, Telegram goal verify stay in policy/controllers with tests
   ([ADR-0001](adr-0001-feature-ownership.md)).
4. New presentation code must not grow unbounded branching; complexity ratchet
   (PR #90) will block new hotspots once active.

## Alternatives

- **Keep only Compose `remember` forever** — loses clear intent/state boundary.
- **MVI with global store** — heavier than needed; local UDF per feature preferred.
- **Immediate full ViewModel migration** — high risk to overlay/STT lifecycle.

## Consequences

- Reviewers expect intent → state → effect shape on new UI work.
- CURRENT controllers are accepted legacy holders documented here, not hidden.
- Planned `DetektComplexityRatchet` / `KtlintFormatGate` protect new UI code
  quality without rewriting history in this PR.

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `DetektComplexityRatchet` | Planned (not yet active) | New complex methods blocked |
| `KtlintFormatGate` | Planned (not yet active) | Formatting on touched files |
| `KonsistLayerDependencyDirection` | Planned (not yet active) | UI depends inward only |
