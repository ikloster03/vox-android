# Design — Assistant safety regression evidence

## Context

MicLifecyclePolicyTest and ReleaseE2eSmokeTest exercise different parts of safety. A passing policy test alone cannot establish that the assistant respects a refusal. Related implementation steps 01–03. Owner authorized OpenSpec **apply** for roadmap 09/24 (PR #91).

## Goals / Non-Goals

- Goal — Expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.
- Scope — preserve unrelated Vox behavior and existing user data. Do not change product behaviour except to fix a real violation the new tests expose.
- Non-goal — re-implement focused unit matrices already covered by #83–#87 suites; map them instead (see `RULE_TEST_MAP.md`).

## Decisions

1. Document rule → JVM test map in `RULE_TEST_MAP.md` and reference it from the delta spec.
2. Extend releasee2e with compositions using controlled clocks, fake tools and recorded node trees; drive callbacks explicitly (no sleeps); assert tool invocation counts plus spoken/persisted outcomes. Cancelled+late STT is driven through `OverlayVoiceSession`, the overlay STT → gate → session seam extracted because `AssistantOverlayScreen` is a Composable.
3. Keep TalkBack focus and overlay visibility on the physical-device checklist (`DEVICE_CHECKLIST.md`) with safe `Vox тест …` data only.
4. Prove each new case fails on a deliberately incorrect fake outcome; record command + failing output in the PR (do not commit the broken variant).

## Risks / Trade-offs

Timing-based tests can pass intermittently. Drive callbacks explicitly and assert tool invocation counts as well as spoken and persisted outcomes. Run `releaseE2eSmokeTest` ≥5× locally before the final ×2 gate.

## Verification

- `openspec validate enforce-assistant-invariants --strict`
- `./gradlew lintDebug testDebugUnitTest assembleDebug`
- `./gradlew releaseE2eSmokeTest` twice on the final head (after ≥5 anti-flake runs)
- Device checklist remains unticked until Xiaomi 17 / HyperOS 3.0.303.0 / TalkBack
