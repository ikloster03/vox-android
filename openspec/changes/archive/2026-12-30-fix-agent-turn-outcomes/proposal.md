# Proposal — Explicit turn outcomes

## Why

AgentOrchestrator formats a confirmed tool error as assistant text while VoiceCallHandoffSessionPolicy may still infer success from a null error.

## What Changes

- Use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.
- Cover confirmed success, rejection, follow-up, tool failure, exhausted budget and local answers in the session policy and release smoke suite.

## Capabilities

### New Capabilities



### Modified Capabilities

- `agent-tools` — Use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.

## Impact

Roadmap 03/24. Related implementation steps 01. Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary. Feed the outcome through AgentSessionController and ActionTransparencyCoordinator after goal verification.
