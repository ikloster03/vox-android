# Proposal — Personal task presentation continuity

## Why

Personal tasks have projects, due dates and quick entry that must remain distinct from Plan automation. Recomposition can repeat effects if edits lack a single owner.

## What Changes

- Preserve task filters, draft state and single execution of user actions across lifecycle changes.
- Exercise duplicate submit, project deletion confirmation, RU/EN dates, keyboard overlap and accessible labels.

## Capabilities

### New Capabilities

- `offline-tasks` — Preserve task filters, draft state and single execution of user actions across lifecycle changes.

### Modified Capabilities



## Impact

Roadmap 20/24. Related implementation steps 19. Move personal task presentation into a feature route and TasksViewModel with immutable state and typed actions. Reuse VoxTasksStore and collect state with lifecycle awareness while keeping focus and keyboard control local.
