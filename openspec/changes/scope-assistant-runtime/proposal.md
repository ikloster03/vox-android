# Proposal — Session-scoped assistant ownership

## Why

AssistRuntime exposes mutable host, agentSession and actionTransparency references. Rebinding a service can leave callbacks pointing to a previous host.

## What Changes

- Isolate assistant sessions across service restarts and release session resources exactly once on final teardown.
- Test idempotent close, process recreation and delayed STT and TTS callbacks with a fake owner and a TalkBack device run.

## Capabilities

### New Capabilities



### Modified Capabilities

- `voice-overlay` — Isolate assistant sessions across service restarts and release session resources exactly once on final teardown.

## Impact

Roadmap 18/24. Related implementation steps 17. Move runtime references into an injected owner with explicit attach, detach and close semantics. Tag callbacks by session generation and release STT, TTS, overlay and service references on definitive shutdown.
