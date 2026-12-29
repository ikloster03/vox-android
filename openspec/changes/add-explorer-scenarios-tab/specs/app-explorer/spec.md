## ADDED Requirements

### Requirement: Explorer Scenarios Tab
Settings «Исследователь приложений» SHALL expose two tabs: Exploration (existing read-only maps / batch) and Scenarios («Сценарии»). The Scenarios tab SHALL list scenarios grouped by default-app category with compact ≤2-line rows, an enable switch per row, per-category and global «run enabled» actions, a FAB to add a custom scenario, and TalkBack-friendly semantics using the dark forest-green MaterialTheme.

#### Scenario: Tabs switch surfaces
- **WHEN** the user opens App Explorer and selects «Сценарии»
- **THEN** the Scenarios list is shown instead of the exploration map list, without leaving the Explorer route

#### Scenario: Enable switch persists
- **WHEN** the user toggles a scenario’s enable switch
- **THEN** the enabled flag is persisted offline and restored on next open

### Requirement: Scenario Model And Persistence
The system SHALL model each `Scenario` with `id`, `categoryId` (default-app category key), title, `type` (`BUILTIN` | `CUSTOM`), `enabled`, prompt/goal text, optional ordered sub-steps, optional verifier id, `mutating`, and optional `cleanupScenarioId`. Builtin pack definitions SHALL live in versioned code with RU/EN titles. Enabled overrides for builtins and all custom scenarios SHALL persist in `vox_local.db` with a schema migration and a migration unit test.

#### Scenario: Builtin pack merge
- **WHEN** the Scenarios registry loads
- **THEN** code-defined builtins are merged with persisted enable flags and custom rows without duplicating ids

#### Scenario: Migration preserves prior data
- **WHEN** an existing v2 database upgrades
- **THEN** tasks and notes remain intact and scenario tables are created

### Requirement: Builtin Scenario Packs Are Safe
Builtin packs MUST NOT send messages or email, place calls, purchase, or post. Other categories MAY only include safe non-sending scenarios. Builtin scenarios SHALL run as deterministic routines that refuse such controls.

#### Scenario: No sending builtins
- **WHEN** the builtin registry is inspected
- **THEN** no builtin scenario prompt or step instructs sending a message, email, call, purchase, or public post

### Requirement: Clocks Builtin Pack
The Clocks pack SHALL provide `alarm.create|edit|disable|enable|delete`, `timer.start|stop`, `stopwatch.start|stop`, and `worldclock.add_city` with cleanup, using idempotent `set_toggle`, `AlarmGoalVerifier`, and safe vertical-list scroll.

#### Scenario: Alarm delete is labeled
- **WHEN** `alarm.delete` runs
- **THEN** it targets only the «Vox тест» alarm created by the run (or skips if that artifact cannot be identified)

#### Scenario: World clock unsupported
- **WHEN** the target clock app has no world clock UI
- **THEN** `worldclock.add_city` is recorded as `UNSUPPORTED` without failing the whole batch

### Requirement: Custom Scenarios Via Agent Pipeline
Custom scenarios SHALL store a user title and plain prompt plus category (or assigned default app). Running a custom scenario SHALL submit the prompt through the normal ReAct agent pipeline with that category’s default app as the intended target, including existing ConfirmationGuard rules (channel-less generic send asks; deletes always ask).

#### Scenario: Custom add and run
- **WHEN** the user adds a custom scenario via FAB / QuickAdd and runs it
- **THEN** the agent receives the prompt and the result is recorded as PASSED, FAILED, SKIPPED, or UNSUPPORTED

#### Scenario: Custom delete UI
- **WHEN** the user taps trash on a custom scenario
- **THEN** a confirmation dialog is shown before the row is removed from storage

### Requirement: Scenario Runner And Batch Modes
The system SHALL support running a single scenario, all enabled scenarios for one category/app, or all enabled scenarios across default apps sequentially, reusing batch-runner lifecycle patterns (progress, Home between targets, continue-on-failure, no auto-resume after kill). Overlay Stop SHALL cancel the scenario run immediately. The microphone SHALL stay off during runs. The engine SHALL NOT TTS-read all screen nodes.

#### Scenario: Stop cancels promptly
- **WHEN** the user presses overlay Stop during a scenario batch
- **THEN** the active scenario and remaining queue stop immediately, bounded cleanup of run-created artifacts follows, and partial results are kept

#### Scenario: Run all enabled
- **WHEN** the user confirms «Запустить все включённые»
- **THEN** enabled scenarios for assigned, launchable, non-sensitive default apps run sequentially

### Requirement: Delete Safety And Mutating Cleanup
Before a run that includes delete or removal steps, the UI SHALL show a confirmation dialog listing exactly what will be created and deleted. Delete steps MAY only target artifacts the run itself created (tracked by label and/or time window). If the artifact cannot be positively identified, the delete SHALL be skipped and reported. Mutating builtin scenarios SHALL always attempt their cleanup scenario after failure or Stop when possible, and report leftovers honestly.

#### Scenario: Confirmation lists artifacts
- **WHEN** a run includes creating then deleting «Vox тест»
- **THEN** the confirmation copy names that artifact before the run starts

#### Scenario: Unidentifiable delete is skipped
- **WHEN** cleanup cannot positively identify the run-created artifact
- **THEN** delete is skipped, status reflects the skip, and no other user data is deleted

### Requirement: Scenario Results And Shareable Report
Each scenario result SHALL record `PASSED | FAILED | SKIPPED | UNSUPPORTED`, steps, duration, verifier detail, and cleanup status. The system SHALL produce an anonymized shareable report file through the existing redactor, consistent with batch exploration report hygiene. Successful scenario runs MAY feed ActionMemory / recipes the same way normal successful agent turns do.

#### Scenario: Report is redacted
- **WHEN** a scenario batch summary is shared
- **THEN** secrets and personal identifiers are scrubbed by the SelfCheck-style redactor
