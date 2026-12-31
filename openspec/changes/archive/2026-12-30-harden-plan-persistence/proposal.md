# Proposal — Durable Plan writes

## Why

PlanRepository publishes changes before overwriting JSON and maps decoding failure to an empty plan. A failed save can therefore hide previously committed tasks.

## What Changes

- Keep the last committed Plan snapshot recoverable across write failures, temporary I/O errors and corrupted input.
- On a failed resume, do not run the agent under the previous task. A new task may run unsaved with its own id.
- Inject short writes, malformed primary and backup, missing first-run file and restart after successful replacement.

## Capabilities

### New Capabilities



### Modified Capabilities

- `task-plan` — Keep the last committed Plan snapshot recoverable across write failures and corrupted input.

## Impact

Roadmap 04/24. Owner approved OpenSpec apply. Stage each mutation under the
repository lock, atomically replace the JSON file with same-content backup
refresh and publish only after commit. Keep existing IDs and serialized fields.
Typed mutation results flow to Plan UI, agent tools, and ActionTransparencyCoordinator.
