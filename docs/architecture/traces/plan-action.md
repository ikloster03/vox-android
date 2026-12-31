# Trace: Plan action (CURRENT vs TARGET)

This trace follows **resume / run a Plan task** through the graphs in the
[decision index](../README.md). It documents behavior; it does not change it.

Standing invariants involved: Plan status from explicit turn results; orphaned
`IN_PROGRESS` → `PAUSED` on startup; overlay removed on pause; honest tool
results.

## CURRENT graph

```text
UI (Compose)
  ui.plan.PlanScreen / PlanTaskRow / PlanRunActions
       │  reads PlanTask + ActionRunSnapshot
       ▼
ui.assistant.AgentSessionController
       │  begin/resume user task
       ▼
ui.assistant.ActionTransparencyCoordinator
       │  planRepository + installHooks / resumePlanTask
       ▼
data.PlanRepository  (:app data — file-backed plan store)
       │
       ├─► core-agent (AgentOrchestrator, tools, confirmation)
       │         │
       │         ▼
       │    feature-a11y (semantic UI actions when tools need the screen)
       │
       └─► AssistRuntime / overlay session (TTS, STT gates)

VoxApp (composition root) wires PlanRepository, AgentSessionController,
ActionTransparencyCoordinator on applicationScope ([ADR-0005](../adr-0005-di-scopes-and-coroutine-safety.md)).
```

Notes on CURRENT:

- `PlanRunActions` is a pure helper over `ActionRunSnapshot` (live RUNNING id).
- Persistence and status transitions live in `PlanRepository` under `data`, while
  orchestration hooks live under `ui.assistant` — a layering smell tracked as
  TARGET-T1, not rewritten here.
- `:core-data` is **not** on this Plan-file path today (Plan uses app files);
  notes/tasks/scenarios SQLite are.

## TARGET graph (proposed — modules not claimed as existing)

```text
Plan presentation (Compose + ViewModel/UDF holder)     [TARGET]
       │ intents only
       ▼
Plan application / domain policies                     [TARGET — not a Gradle module yet]
  (status transitions, resume eligibility, orphan repair)
       │ ports
       ▼
Plan repository adapter  →  storage
Agent application        →  :core-agent tools
Device actions port      →  :feature-a11y adapters
```

Transitions:

| Step | Label |
|------|-------|
| Move status derivation out of UI coordinators into domain policies | TARGET-T1 |
| Keep presentation free of file I/O | TARGET-T1 |
| Agent and a11y remain adapters behind ports | TARGET-T3 / T4 |

## Fitness checks (for this path)

| Check | Status |
|-------|--------|
| `KonsistLayerDependencyDirection` | Planned (PR #89, not yet active) |
| `KonsistNoDataImportsPresentation` | Planned (PR #89) — Plan path should not grow new data→ui edges |
| `DetektComplexityRatchet` | Planned (PR #90) — coordinators already large |
| Release E2E / unit Plan tests | Active product gates (unchanged) |
