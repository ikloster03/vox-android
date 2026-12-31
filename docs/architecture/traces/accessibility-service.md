# Trace: Accessibility service (CURRENT vs TARGET)

This trace follows **`VoxAccessibilityService`** through the graphs in the
[decision index](../README.md). Documentation only; product behavior unchanged.

Standing invariants involved: TalkBack coexistence; overlay attach via service
context + `WindowManager`; overlay removed on pause; clear `instance` on
`onUnbind` / `onDestroy`; semantic click before gesture fallback; no reading all
nodes aloud unless asked.

## CURRENT graph

```text
Android framework
       │ binds AccessibilityService
       ▼
:feature-a11y
  VoxAccessibilityService
    ├─ ScreenDistiller / window picker (exclude own, SystemUI, IME, OEM plugins)
    ├─ SemanticClickHelper / TelegramAdapter / scroll policies
    ├─ ActionHighlightOverlay / ActionStopOverlay (service context)
    └─ explorer / vision helpers
       │
       │  used by
       ▼
:app AssistRuntime / device bridges / data.scenarios / media cleanup
       │  tool calls from
       ▼
:core-agent AgentOrchestrator + BuiltinTools
       │
       ▼
UI / TTS feedback (AssistRuntime, overlay in :app)

Module deps today:
  :feature-a11y → :core-debug, :core-data
  :app → :feature-a11y (and other cores)
```

Notes on CURRENT:

- Service is the owner of a11y windows and overlays ([ADR-0001](../adr-0001-feature-ownership.md),
  [ADR-0005](../adr-0005-di-scopes-and-coroutine-safety.md)).
- `:app` calls into `ru.vox.feature.a11y.*` heavily from `AssistRuntime` (presentation
  orchestration depending on feature APIs — acceptable CURRENT edge; still avoid
  reverse feature → app).
- Some `:app` data types reach UI navigation (`AppExplorerSession` →
  `VoxNavigation`) while coordinating exploration that also uses a11y — debt
  listed in the index.

## TARGET graph (proposed — not implemented)

```text
:feature-a11y (adapters: service, click, telegram, OEM strategies)
       implements ports defined by
domain / application policies for UI automation          [TARGET]
       used by
:core-agent tools (orchestration only)
       used by
presentation (overlay UDF)                               [TARGET MVVM/UDF]
```

Transitions:

| Step | Label |
|------|-------|
| Keep Android `AccessibilityService` at the adapter edge | TARGET-T3 |
| Pure click/send/verify policies testable without service | TARGET-T1 |
| Forbid `:feature-a11y` → `:app` if it ever appears | TARGET-T4 |

## Fitness checks (for this path)

| Check | Status |
|-------|--------|
| `GradleForbiddenModuleEdges` | Planned (PR #89, not yet active) |
| `GradleNoModuleCycles` | Planned (PR #89, not yet active) |
| `KonsistNoDomainImportsAndroid` | Planned (PR #89) — when automation policies live in domain |
| `DetektComplexityRatchet` | Planned (PR #90) — service file is large |
| Device Verification Checklist / unit a11y tests | Active product gates (unchanged) |
