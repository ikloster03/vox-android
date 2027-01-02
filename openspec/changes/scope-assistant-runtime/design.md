# Design — Session-scoped assistant ownership

## Context

AssistRuntime exposes mutable host, agentSession and actionTransparency references. Rebinding a service can leave callbacks pointing to a previous host. Related implementation steps 17.

## Goals / Non-Goals

- Goal — Isolate assistant sessions across service restarts and release session resources exactly once on final teardown.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Move runtime references into an injected owner with explicit attach, detach and close semantics. Tag callbacks by session generation and release STT, TTS, overlay and service references on definitive shutdown.

## Risks / Trade-offs

Host rotation and service death have different lifetimes. Detach UI collectors independently while enforcing microphone shutdown whenever input closes.

## Verification

Test idempotent close, process recreation and delayed STT and TTS callbacks with a fake owner and a TalkBack device run. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
