# Design — Assistant safety regression evidence

## Context

MicLifecyclePolicyTest and ReleaseE2eSmokeTest exercise different parts of safety. A passing policy test alone cannot establish that the assistant respects a refusal. Related implementation steps 01–03.

## Goals / Non-Goals

- Goal — Expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Map safety rules to existing JVM tests and extend releasee2e with controlled clocks, fake tools and recorded node trees. Keep TalkBack focus and overlay visibility on the physical-device checklist.

## Risks / Trade-offs

Timing-based tests can pass intermittently. Drive callbacks explicitly and assert tool invocation counts as well as spoken and persisted outcomes.

## Verification

Run the suite twice offline and demonstrate failures with deliberately incorrect fake outcomes, then document TalkBack focus checks. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
