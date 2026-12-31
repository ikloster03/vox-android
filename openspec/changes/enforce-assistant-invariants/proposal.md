# Proposal — Assistant safety regression evidence

## Why

MicLifecyclePolicyTest and ReleaseE2eSmokeTest exercise different parts of safety. A passing policy test alone cannot establish that the assistant respects a refusal.

## What Changes

- Expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.
- Map safety rules to existing JVM tests (`RULE_TEST_MAP.md`); extend releasee2e only for cross-cutting gaps.
- Run the suite offline (≥5 anti-flake + ×2 gate) and demonstrate failures with deliberately incorrect fake outcomes, then document TalkBack focus checks.

## Capabilities

### New Capabilities

- `assistant-safety-verification` — Expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.

### Modified Capabilities

## Impact

Roadmap 09/24 (PR #91). Implementation tasks 1.1–3.2. Keep TalkBack focus and overlay visibility on the physical-device checklist. Do not archive; do not touch roadmap PRs #88–#90.
