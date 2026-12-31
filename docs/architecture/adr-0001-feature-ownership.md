---
id: ADR-0001
title: Feature ownership
status: Accepted
date: 2026-12-31
supersedes: ADR-0098
superseded_by: null
fitness_checks:
  - id: KonsistLayerDependencyDirection
    status: planned
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: KonsistNoDataImportsPresentation
    status: planned
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: ArchitectureAdrReview
    status: active
    source: scripts/check-architecture-adrs.sh
---

# ADR-0001: Feature ownership

## Status

Accepted

## Context

Contributors lack a shared rule for where new execution policy and state belong.
AGENTS.md lists product safeguards but the short module map omitted `:core-data`,
and policy classes have grown inside `:app` presentation and data packages.
Three `data` files already import `ui` types (see [decision index](README.md)).

## Decision

1. Every product capability has a **feature owner** module or package family:
   - Voice overlay / Plan / chat UI → `:app` (`ui.assistant`, `ui.plan`, …)
   - Agent tools / confirmation / anti-hallucination → `:core-agent`
   - Accessibility / Telegram UI automation → `:feature-a11y`
   - STT → `:core-audio-stt`
   - Local notes/tasks/scenarios persistence → `:core-data`
   - Diagnostics logging → `:core-debug`
2. **Execution policy** (confirmation, mic lifecycle, send guards, Plan status
   derivation, goal verification) is owned by the feature that owns the
   invariant. Prefer pure Kotlin objects with unit tests.
3. New code must not add `ru.vox.assistant.data` → `ru.vox.assistant.ui` imports.
   Existing three edges are debt tracked for TARGET-T2, not a license to expand.
4. Cross-feature reuse goes through stable APIs (`:core-*`, `:feature-*`), not
   by reaching into another feature's private UI types.

## Alternatives

- **Everything in `:app`** — fastest short-term, already causing data↔ui cycles.
- **Strict micro-modules per screen** — too much Gradle surface for the team size.
- **Framework DI + automatic owners** — rejected until composition root stabilizes
  ([ADR-0005](adr-0005-di-scopes-and-coroutine-safety.md)).

## Consequences

- Reviewers ask “who owns this invariant?” before merging policy.
- OpenSpec capability specs map to owners above.
- Planned Konsist checks will fail new forbidden ownership edges once PR #89 lands.
- Supersedes the illustrative [ADR-0098](examples/adr-0098-example-legacy-policy-placement.md);
  replacement narrative: [ADR-0099](examples/adr-0099-example-execution-policy-owner.md).

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `KonsistLayerDependencyDirection` | Planned (not yet active) | New policy packages depend only downward |
| `KonsistNoDataImportsPresentation` | Planned (not yet active) | No new `data` → `ui` imports |
| `ArchitectureAdrReview` | Active | This ADR remains linked and valid |
