# Trace: Plan action (CURRENT vs TARGET)

This trace follows **resume / run a Plan task** through the graphs in the
[decision index](../README.md). It documents behavior; it does not change it.

Standing invariants involved: Plan status from explicit turn results; orphaned
`IN_PROGRESS` → `PAUSED` on startup; overlay removed on pause; honest tool
results.

## CURRENT graph

```text
PlanScreen → PlanTaskRow.onResume (enabled via PlanRunActions.canResume)
  1. ActionTransparencyCoordinator.prepareUiResume(task)
  2. AgentSessionController.submit(agentText, planTaskId) → runTurn
       ├─ beginUserTask on ActionTransparencyCoordinator
       │    └─ PlanRepository.find / markInProgress (file store in :app)
       ├─ AgentOrchestrator.handleUserText (:core-agent, normal agent path)
       │    └─ tool callbacks supplied by DefaultAssistRuntimeHost (:app)
       │         └─ VoxAccessibilityService (:feature-a11y) for screen tools
       └─ ActionTransparencyCoordinator.onAgentTurnFinished
            └─ PlanRepository persists the resulting transition
```

[VoxApp](../../../app/src/main/java/ru/vox/assistant/VoxApp.kt) wires the session
and coordinator and installs hooks at startup ([ADR-0005](../adr-0005-di-scopes-and-coroutine-safety.md)).
The diagram follows the [screen callback](../../../app/src/main/java/ru/vox/assistant/ui/plan/PlanScreen.kt)
and [session](../../../app/src/main/java/ru/vox/assistant/ui/assistant/AgentSessionController.kt).
The agent tool callback `resumePlanTask` is a separate entry point.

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
| `DetektComplexityRatchet` | Active (PR #90) — coordinators already large; new complexity blocked |
| Release E2E / unit Plan tests | Active product gates (unchanged) |
