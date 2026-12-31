# Proposal — Owned asynchronous work

## Why

Session, screen and process lifetimes overlap in VoxApp and AgentSessionController. A callback can outlive the UI that initiated it.

## What Changes

- Cancel work with its owning lifetime and prevent stale callbacks from mutating a replacement session.
- Advance virtual time through cancellation, rotation and concurrent close events and assert no orphan child jobs.

## Capabilities

### New Capabilities

- `async-lifecycle` — Cancel work with its owning lifetime and prevent stale callbacks from mutating a replacement session.

### Modified Capabilities



## Impact

Roadmap 11/24. Related implementation steps 10. Inject dispatcher providers and assign screen, service, session and application jobs to explicit owners. Propagate CancellationException and isolate durable commits from short-lived collectors.
