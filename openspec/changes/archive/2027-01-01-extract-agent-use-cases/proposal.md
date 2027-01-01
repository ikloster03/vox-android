# Proposal — Stable tool dispatch contracts

## Why

Tools.kt combines unrelated registrations and AgentOrchestrator coordinates provider calls, safety and execution. Splitting them risks changing the wire contract.

## What Changes

- Preserve public tool schemas, authorization, execution budgets and result semantics across independently registered tool groups.
- Replay success, corrective retry, provider fallback, step exhaustion and cancellation with deterministic mocks.

## Capabilities

### New Capabilities



### Modified Capabilities

- `agent-tools` — Preserve public tool schemas, authorization, execution budgets and result semantics across independently registered tool groups.

## Impact

Roadmap 16/24. Related implementation steps 03, 15. Extract messaging, navigation, accessibility and Plan registrations behind a registry that rejects duplicate names. Separate turn planning, guarded invocation and outcome mapping while keeping the existing orchestrator facade.
