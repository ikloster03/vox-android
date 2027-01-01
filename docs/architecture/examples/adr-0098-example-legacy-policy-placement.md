---
id: ADR-0098
title: Example — legacy unrestricted policy placement
status: Superseded
date: 2026-12-01
supersedes: null
superseded_by: ADR-0099
fitness_checks:
  - id: ArchitectureAdrReview
    status: active
    source: scripts/check-architecture-adrs.sh
---

# ADR-0098: Example — legacy unrestricted policy placement

## Status

Superseded by [ADR-0099](adr-0099-example-execution-policy-owner.md)

## Context

Illustrative historical decision used as a **supersession fixture**. It models
an early rule: “any Kotlin file under `:app` may host execution policy.”

## Decision

(Historical) Place confirmation, mic, and Plan status rules anywhere under
`:app` without naming an owner or dependency direction.

## Alternatives

- Dedicated policy packages — deferred at the time.

## Consequences

- Data layers began importing UI types.
- Superseded so both records stay discoverable with rationale for the replacement.

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `ArchitectureAdrReview` | Active | Superseded ADRs remain linked via `superseded_by` |
