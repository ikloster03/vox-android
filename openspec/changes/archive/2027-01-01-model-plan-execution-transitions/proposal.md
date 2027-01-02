# Proposal — Legal Plan execution transitions

## Why

PlanRepository, session callbacks and ActionTransparencyCoordinator can independently decide completion. Concurrent terminal events can disagree.

## What Changes

- Enforce one legal transition per run event and preserve stable Plan identity across pause, restart and resume.
- Enumerate legal and forbidden transitions, competing terminal events, old JSON and repeated restart fixtures.

## Capabilities

### New Capabilities



### Modified Capabilities

- `task-plan` — Enforce one legal transition per run event and preserve stable Plan identity across pause, restart and resume.

## Impact

Roadmap 14/24. Related implementation steps 03–05, 12. Model a pure transition table over existing persisted statuses plus transient confirmation state and run identity. Apply verified outcomes atomically and map interrupted or recoverable failures to PAUSED with the last completed step.
