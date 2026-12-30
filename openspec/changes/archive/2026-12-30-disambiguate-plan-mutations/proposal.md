# Proposal — Stable Plan mutation targets

## Why

PlanRepository.findIndexLocked picks the first title or detail substring. A spoken label may match multiple tasks or resolve differently by the time the user agrees.

## What Changes

- Bind Plan edits and deletion to a uniquely selected task and confirm deletion against that identity.
- Test duplicate titles, partial details, exact IDs, stale confirmation and active-run deletion through voice and UI.

## Capabilities

### New Capabilities



### Modified Capabilities

- `task-plan` — Bind Plan edits and deletion to a uniquely selected task and confirm deletion against that identity.

## Impact

Roadmap 05/24. Related implementation steps 01, 04. Separate read-only fuzzy search from mutation resolution. Resolve ID or unique title before prompting and carry the selected ID and displayed summary through execution. Owner approved OpenSpec apply.
