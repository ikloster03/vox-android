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
- Queue keeps pack order and is filtered by category/app assignment (skip unassigned / sensitive / not installed).
- Modes: single id | category | all enabled. A dependent step pulls in the scenario that creates its artifact.
- Builtins run through `BuiltinScenarioExecutor`, a deterministic routine over a `ScenarioDevice`.
  Every press refuses send/call/purchase/post controls; delete presses are allowed only after
  `ScenarioDeleteSafety` confirms exactly one match for an artifact this run created.
- Custom scenarios open the category app and submit the prompt verbatim to `AgentSessionController`.
  Agent confirmations are shown to the user in a dialog; declining skips the scenario.
- `ScenarioArtifactLedger` records each creation attempt before it is issued. Creation is skipped
  when an item with the same label already exists.
- Cleanup is deferred until the last queued step that uses the artifact. After failure or Stop it
  runs under a separate bounded context. A second Stop, user intervention, or Accessibility loss
  abandons cleanup and reports the leftover.
- Stop: register with `OverlayStopDispatcher` (cancel session + agent).
- Report: `ScenarioBatchSummaryFormatter` exports machine codes only and applies `SelfCheckRedactor`;
  shared via FileProvider.
- On PASSED, builtins with a recipe query feed `ActionRecipeRecorder`; custom runs use the agent path.

## Clock pack

Ids under `clocks.*`:
- alarm.create / edit / disable / enable / delete («Vox тест»)
- timer.start / timer.stop
- stopwatch.start / stopwatch.stop
- worldclock.add_city (+ cleanup remove)

The executor uses `ToggleSetPolicy`, `AlarmGoalVerifier`, `ClickOcclusionPolicy` and
`ScrollTargetPolicy.scrollWithTabGuard`. Alarm intents are pinned to the target package.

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
