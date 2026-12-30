# Design — Explicit turn outcomes

## Context

AgentOrchestrator formats a confirmed tool error as assistant text while VoiceCallHandoffSessionPolicy may still infer success from a null error. Related implementation steps 01.

## Goals / Non-Goals

- Goal — Use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary. Feed the outcome through AgentSessionController and ActionTransparencyCoordinator after goal verification.

## Risks / Trade-offs

A valid informational answer can have zero tools. Preserve local time answers and dialer handoff while requiring evidence for claimed device work.

## Verification

Cover confirmed success, rejection, follow-up, tool failure, exhausted budget and local answers in the session policy and release smoke suite. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
