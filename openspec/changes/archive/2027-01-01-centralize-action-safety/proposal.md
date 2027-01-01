# Proposal — Shared action authorization

## Why

ConfirmationGuard, tool sensitivity metadata and channel selection currently participate in separate decisions. Different entry points can disagree about destructive actions.

## What Changes

- Apply the same consent rules across voice, text and resumed actions and bind approval to one immutable action target.
- Exercise the routing matrix and concurrent double-confirmation for projects, notebooks, Plan and forget-fact actions.

## Capabilities

### New Capabilities



### Modified Capabilities

- `agent-tools` — Apply the same consent rules across voice, text and resumed actions and bind approval to one immutable action target.

## Impact

Roadmap 15/24. Related implementation steps 01, 05, 12. Centralize classification and pending consent in a domain policy returning allow, clarify, confirm or deny. Include canonical arguments and target identity in a single-use decision and invalidate it on edits or session changes.
