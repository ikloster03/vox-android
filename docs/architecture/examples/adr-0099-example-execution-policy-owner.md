---
id: ADR-0099
title: Example — execution policy owner and direction
status: Accepted
date: 2026-12-31
supersedes: ADR-0098
superseded_by: null
fitness_checks:
  - id: KonsistNoDataImportsPresentation
    status: planned
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: KonsistLayerDependencyDirection
    status: planned
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: ArchitectureAdrReview
    status: active
    source: scripts/check-architecture-adrs.sh
---

# ADR-0099: Example — execution policy owner and direction

## Status

Accepted (illustrative supersession pair; live rule is also [ADR-0001](../adr-0001-feature-ownership.md))

## Context

Replaces [ADR-0098](adr-0098-example-legacy-policy-placement.md). Contributors
adding an execution policy need a discoverable owner, dependency direction, and
fitness check name.

## Decision

When adding an execution policy:

1. **Domain owner** — the feature that owns the invariant (e.g. Telegram send →
   `:feature-a11y` + assistant guards; Plan status → Plan/action-transparency
   owner in `:app` / documented aggregate).
2. **Allowed dependency direction** — policy may be used by presentation and
   data; policy must not import Compose UI. Data must not import presentation to
   reach the policy.
3. **Intended fitness check** — `KonsistNoDataImportsPresentation` and
   `KonsistLayerDependencyDirection` (planned in PR #89, not yet active).

## Alternatives

- Keep ADR-0098 — rejected; ownership was undefined.

## Consequences

- Both ADR-0098 and ADR-0099 remain in `examples/` for review tooling and humans.
- Rationale for replacement is this decision’s Context + Decision.

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `KonsistNoDataImportsPresentation` | Planned (not yet active) | Policy placement does not create data→ui edges |
| `KonsistLayerDependencyDirection` | Planned (not yet active) | Direction holds |
| `ArchitectureAdrReview` | Active | Supersession links resolve |
