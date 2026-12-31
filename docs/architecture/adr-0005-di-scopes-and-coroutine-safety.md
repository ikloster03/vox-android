---
id: ADR-0005
title: DI scopes and coroutine safety
status: Accepted
date: 2026-12-31
supersedes: null
superseded_by: null
fitness_checks:
  - id: DetektComplexityRatchet
    status: planned
    source: openspec/changes/add-kotlin-quality-baselines (PR #90)
  - id: KonsistLayerDependencyDirection
    status: planned
    source: openspec/changes/add-architecture-fitness-tests (PR #89)
  - id: ArchitectureAdrReview
    status: active
    source: scripts/check-architecture-adrs.sh
---

# ADR-0005: DI scopes and coroutine safety

## Status

Accepted

## Context

`VoxApp` is the manual composition root: it constructs stores, `PlanRepository`,
`AgentSessionController`, `ActionTransparencyCoordinator`, explorer/scenario
sessions, and a process-wide `applicationScope =
CoroutineScope(SupervisorJob() + Dispatchers.IO)`. Accessibility overlays must
use the `AccessibilityService` context, not `applicationContext`. STT must stop
when the assistant closes. These lifecycle rules are easy to break with careless
coroutine launches or wrong scopes.

## Decision

1. **DI style (CURRENT):** manual constructor injection via `VoxApp` and
   explicit parameters. No Hilt/Koin requirement. Framework DI may be proposed
   in a future ADR; until then do not add a second competing container.
2. **Scopes:**
   - **Application:** long-lived stores, repositories, agent session, recipe
     matcher — tied to `VoxApp` / `applicationScope`.
   - **Session / overlay:** listening, TTS turn, in-flight agent turn — cancelled
     on dismiss/stop/pause paths; never restart STT after TTS completion by default.
   - **Service:** `VoxAccessibilityService` owns overlay/`WindowManager`; clear
     `instance` on `onUnbind` / `onDestroy`.
3. **Coroutine safety:**
   - Use `SupervisorJob` at application scope so one failure does not cancel all work.
   - UI collectors use structured concurrency (`viewModelScope` TARGET, or
     composition-aware scopes TODAY).
   - Never `GlobalScope` for product flows.
   - `runCatching` / `try` must log + leave a diagnosable state (AGENTS.md).
4. **Threading:** Accessibility node work and semantic actions stay on the
   service’s expected threads; do not hop to `Dispatchers.Main` for overlay
   attach using the wrong context.

## Alternatives

- **Hilt immediately** — useful later; premature while ownership/layers settle.
- **Everything on Main** — ANR risk for agent/a11y.
- **Unmanaged threads** — rejected; coroutines only for new async work.

## Consequences

- New services get an explicit owner scope in the PR description.
- Lazy wiring (e.g. recipe gateway → transparency) is allowed to break init
  cycles but must stay documented.
- Complexity of composition roots is constrained by planned Detekt ratchet
  (PR #90), not rewritten here.

## Fitness check

| Check | Status | Verifies |
|-------|--------|----------|
| `DetektComplexityRatchet` | Planned (not yet active) | Composition/orchestrators do not grow unchecked |
| `KonsistLayerDependencyDirection` | Planned (not yet active) | Wiring stays at outer layers |
| `ArchitectureAdrReview` | Active | Decision remains discoverable |
