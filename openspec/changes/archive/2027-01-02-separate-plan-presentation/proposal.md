# Proposal — Plan presentation consistency

## Why

Plan screens and voice controls share execution state. An independently cached UI status can misrepresent an interrupted or resumed run.

## What Changes

- Render authoritative Plan transitions consistently across the list, editor and completed view without replaying commands.
- Verify list filtering, completed count, stale dialog rejection, recreation and repeated resume using a fake execution owner.

## Capabilities

### New Capabilities



### Modified Capabilities

- `task-plan` — Render authoritative Plan transitions consistently across the list, editor and completed view without replaying commands.

## Impact

Roadmap 21/24. Related implementation steps 14, 19. Introduce PlanViewModel and lifecycle-aware routes consuming the execution and repository contracts. Send resume, pause and confirmed deletion through ID-based use cases and derive counts from the same state.
