## ADDED Requirements

### Requirement: No Idle Periodic Snapshots
Event-driven accessibility tree distillation (`scheduleDistill` on window
state/content changes) SHALL run only while a task, App Explorer, or Scenario run
is active (via `ActionAutomationHooks.isExecutionRunning`), or when a caller
requests an on-demand snapshot (`currentScreenJson` / `currentDistilledNodes` /
explorer snapshot). When idle, continuous `TYPE_WINDOW_CONTENT_CHANGED` events
MUST NOT trigger background distill logs or work.

#### Scenario: Idle Telegram does not distill
- **WHEN** no agent/explorer/scenario execution is running and Telegram emits
  content-change events
- **THEN** `scheduleDistill` does not run and no idle `snapshot pkg=` debug spam is produced

#### Scenario: Active run still debounces distill
- **WHEN** execution is running and a window content change arrives
- **THEN** distillation is scheduled with the existing debounce

#### Scenario: On-demand read still works idle
- **WHEN** a tool or scenario requests `currentDistilledNodes` while idle
- **THEN** a fresh distill still occurs for that call
