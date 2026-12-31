---
id: ADR-0002
title: Clean Architecture Lite
status: Accepted
date: 2026-12-31
supersedes: null
superseded_by: null
fitness_checks:
  - id: KonsistLayerDependencyDirection
    status: active
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: KonsistNoDomainImportsAndroid
    status: active
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: GradleForbiddenModuleEdges
    status: active
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: GradleNoModuleCycles
    status: active
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
---

# ADR-0002: Clean Architecture Lite

## Status

Accepted

## Context

Vox already separates some concerns into Gradle modules (`:core-agent`,
`:feature-a11y`, `:core-data`), but `:app` still mixes presentation, data, and
device bridges. Full Clean Architecture with many modules would slow delivery.
We need a **lite** rule set that documents CURRENT reality and TARGET direction
without pretending target modules already exist.

## Decision

Adopt **Clean Architecture Lite**:

1. **Dependency rule (TARGET):** source code dependencies point inward —
   presentation → application/domain ← data/adapters. The inner layer defines
   ports. Adapters implement them and the composition root wires them. At runtime
   a policy can call a port without importing its implementation or Android.
2. **CURRENT allowed reality:** `:app` hosts presentation and much data; pure
   policy objects inside `:app` or `:feature-a11y` are preferred over new
   Android-coupled god classes. Module edges must stay acyclic as listed in the
   [decision index](README.md).
3. **Ports over concrete UI types:** device/data adapters must not depend on
   Compose screens or navigation enums long-term (TARGET-T2).
4. **Do not invent modules in docs as current.** Introduce `:core-domain` (or
   feature-domain packages) only via a later change that updates
   `settings.gradle.kts` and this index in the same PR.

## Alternatives

- **No layering** — status quo forever; rejected because debt grows silently.
- **Full CA with use-case modules per tool** — high ceremony for current size.
- **Only Gradle modules, no package rules** — insufficient: the three `data`→`ui`
  edges prove in-module rules are required (PR #89).

## Consequences

- ADRs and OpenSpec speak of CURRENT vs TARGET explicitly.
- Refactors that extract domain move policy first, Gradle modules second.
- Dependency checks include `KonsistLayerDependencyDirection`,
  `KonsistNoDomainImportsAndroid`, `GradleForbiddenModuleEdges`,
  `GradleNoModuleCycles` (active via `./scripts/check-architecture-fitness.sh`).

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `KonsistLayerDependencyDirection` | **Active** | Package dependency direction |
| `KonsistNoDomainImportsAndroid` | **Active** (INACTIVE until domain exists) | Domain purity when domain exists |
| `GradleForbiddenModuleEdges` | **Active** | Forbidden Gradle edges |
| `GradleNoModuleCycles` | **Active** | Acyclic module graph |
