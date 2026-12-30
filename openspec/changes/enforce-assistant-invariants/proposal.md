# Proposal — Assistant safety regression evidence

## Why

MicLifecyclePolicyTest and ReleaseE2eSmokeTest exercise different parts of safety. A passing policy test alone cannot establish that the assistant respects a refusal.

## What Changes

- Expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.
- Run the suite twice offline and demonstrate failures with deliberately incorrect fake outcomes, then document TalkBack focus checks.

## Capabilities

### New Capabilities

- `assistant-safety-verification` — Expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.

### Modified Capabilities



## Impact

Roadmap 09/24. Related implementation steps 01–03. Map safety rules to existing JVM tests and extend releasee2e with controlled clocks, fake tools and recorded node trees. Keep TalkBack focus and overlay visibility on the physical-device checklist.
