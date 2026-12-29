# Design: Explorer Scenarios tab

## Storage

- Bump `VoxLocalDbHelper.DATABASE_VERSION` 2 → 3.
- Tables:
  - `scenario_prefs` — `(scenario_id TEXT PRIMARY KEY, enabled INTEGER NOT NULL)` for builtin enable overrides.
  - `custom_scenarios` — full custom rows (id, category_id, title, prompt, mutating, created/updated).
- Builtin definitions stay in code (`BuiltinScenarioPacks`, versioned `BUILTIN_PACK_VERSION`). Merge at read: code defs + prefs + customs.
- No Room — follow existing `SQLiteOpenHelper` pattern (`SqliteVoxTasksStore` / notes).

## Models

```
Scenario {
  id, categoryId, titleRu, titleEn, type(BUILTIN|CUSTOM),
  enabled, prompt, steps: List<ScenarioStep>?,
  verifierId?, mutating, cleanupScenarioId?
}
ScenarioResult { scenarioId, status(PASSED|FAILED|SKIPPED|UNSUPPORTED),
  steps, durationMs, verifierDetail?, cleanupStatus?, error? }
```

## Runner

`ScenarioBatchSession` mirrors `AppExplorerBatchSession`:
- Queue from enabled scenarios filtered by category/app assignment (skip unassigned / sensitive / not installed).
- Modes: single id | category | all enabled.
- Per scenario: open target app → run via `AgentSessionController.submit(prompt)` (custom + builtins with prompt/tool hints) → observe turn completion / confirmation → map to result.
- Builtin delete/cleanup: pre-run confirmation dialog listing artifacts; runtime delete only if artifact tracked (`label`/`taskStartedAt`); else SKIPPED.
- Always attempt `cleanupScenarioId` for mutating builtins after failure/Stop when possible.
- Stop: register with `OverlayStopDispatcher` (cancel session + agent).
- Report: `ScenarioBatchSummaryFormatter` + `SelfCheckRedactor`; share via FileProvider pattern like explorer batch.
- On PASSED: optionally feed `ActionRecipeRecorder` when tools were used (same as normal agent turns — prefer session path so recorder already hooks).

## Clock pack

Ids under `clocks.*`:
- alarm.create / edit / disable / enable / delete («Vox тест»)
- timer.start / timer.stop
- stopwatch.start / stopwatch.stop
- worldclock.add_city (+ cleanup remove)

Prompts / steps reference `set_toggle`, `AlarmGoalVerifier`, vertical-list scroll policy. Delete targets only the labeled test alarm.

## UI

- `AppExplorerListScreen` gains tabs (pattern `MemorySubsectionTabs`): Exploration | Scenarios.
- Scenarios subsection: group by `DefaultAppCategory`; `CompactListRow` + Switch; row → edit sheet; custom trash+confirm; FAB `VoxAbovePillFab` → `VoxQuickAddSheet`; run-all + per-category run.
- Nested settings still hide bottom pill; FAB clearance unchanged.

## Module split

| Piece | Module |
|-------|--------|
| DB schema + SqliteScenarioStore | `:core-data` |
| Builtin packs, runner, report, UI | `:app` |
| Alarm verify / toggle / scroll | reuse `:feature-a11y` |
| Redactor | `:core-debug` |
