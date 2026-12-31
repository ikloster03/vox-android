---
id: ADR-0004
title: Tactical DDD
status: Accepted
date: 2026-12-31
supersedes: null
superseded_by: null
fitness_checks:
  - id: KonsistNoDomainImportsAndroid
    status: active
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: KonsistLayerDependencyDirection
    status: active
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: DetektComplexityRatchet
    status: planned
    source: openspec/changes/add-kotlin-quality-baselines (PR #90)
---

# ADR-0004: Tactical DDD

## Status

Accepted

## Context

Vox encodes rich rules (confirmation, Plan lifecycle, Telegram send verification,
mic gates, OEM scenario profiles). These are domain rules, but they often sit
beside Android UI or AccessibilityService code. We need tactical DDD vocabulary
without a heavyweight strategic redesign.

## Decision

Use **tactical DDD** lightly:

1. **Bounded contexts (owners):** Agent/tools (`:core-agent`), Accessibility
   automation (`:feature-a11y`), Voice/STT (`:core-audio-stt` + overlay in `:app`),
   Plan/tasks/notes persistence (`:app` Plan + `:core-data`), Diagnostics
   (`:core-debug`). Aligns with [ADR-0001](adr-0001-feature-ownership.md).
2. **Aggregates / consistency boundaries:** Plan task status transitions;
   Telegram send session (composer empty + timestamp window); overlay session
   (attach/remove); STT listen gate; confirmation prompts. Mutations go through
   the aggregate’s API, not ad-hoc flag flips.
3. **Domain services / policies:** pure Kotlin objects (`*Policy`, `*Guard`,
   `*Verifier`) with unit tests. Prefer these for execution policy.
4. **Anti-corruption:** OEM / HyperOS strategies stay behind profile ports
   (`docs/device-rom-profiles.md`); do not leak MIUI types into agent tools.
5. **Ubiquitous language:** Plan statuses (`PLANNED`, `IN_PROGRESS`, `PAUSED`,
   `COMPLETED`, `CANCELLED`); honest tool results; no fake «отправлено».

Product invariants remain domain rules, not documentation-only:

- No blind Telegram resend
- Mic only while assistant open and entering a task
- Delete always confirmed
- Overlay disappears on pause/cancel/complete/error
- Orphaned `IN_PROGRESS` → `PAUSED` on startup

## Alternatives

- **Anemic stores + UI if/else** — current failure mode; hard to test.
- **Full domain module tree now** — blocked until extraction PRs exist
  ([ADR-0002](adr-0002-clean-architecture-lite.md)).
- **Event sourcing** — out of scope.

## Consequences

- New execution policy is named and tested as policy/guard/verifier.
- When `:core-domain` (TARGET) appears, policies move there first.
- `KonsistNoDomainImportsAndroid` is wired and reports INACTIVE until domain packages exist.

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `KonsistNoDomainImportsAndroid` | **Active** (INACTIVE until domain exists) | Domain purity |
| `KonsistLayerDependencyDirection` | **Active** | Context boundaries |
| `DetektComplexityRatchet` | Planned (not yet active) | Policies stay small |
