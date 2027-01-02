# Design — Assistant presentation lifecycle

## Context

AssistantOverlayScreen coordinates speech events while the runtime also manages agent work. Host recreation can duplicate prompts or restart listening. Related implementation steps 16, 18.

## Goals / Non-Goals

- Goal — Keep rendering independent of ongoing execution and restrict listening to an active input or confirmation window.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Expose immutable presentation state and typed events through a lifecycle-aware host adapter and screen ViewModel. Keep the service-owned execution, speech resources and cancellation authority outside the view and identify consumable effects by session.

## Risks / Trade-offs

An overlay can be hosted without an activity ViewModelStore. Share the session contract with a service-scoped presenter and release collectors on detach.

## Verification

Verify rotation, text mode, hide, dialer handoff, confirmation and TalkBack focus with fake speech callbacks and on device. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
