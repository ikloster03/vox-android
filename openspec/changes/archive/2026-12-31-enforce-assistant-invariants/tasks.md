# Tasks — Assistant safety regression evidence

## 1. Contract

- [x] 1.1 Capture the case where a cancelled command is followed by a late recognition callback. Verify that the suite detects any tool invocation, microphone restart or completed Plan entry.
- [x] 1.2 Cover the case where the recipient switches after lookup or the composer clears without proof. Verify that the suite rejects an unverified success or a second blind send.

## 2. Implementation

- [x] 2.1 Map safety rules to existing JVM tests and extend releasee2e with controlled clocks, fake tools and recorded node trees.
- [x] 2.2 Keep TalkBack focus and overlay visibility on the physical-device checklist.

## 3. Acceptance

- [x] 3.1 Run the suite offline (≥5 anti-flake) and demonstrate failures with deliberately incorrect fake outcomes, then document TalkBack focus checks. *(Device TalkBack steps written in `DEVICE_CHECKLIST.md` — on-device run still pending.)*
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
  - [x] 3.2a lintDebug / testDebugUnitTest / assembleDebug + releaseE2eSmokeTest ×2 (19/19); anti-flake ×5 also 19/19
        (re-verified after OverlayVoiceSession single-SoT flags + OverlayVoiceSessionTest)
  - [ ] 3.2b Device checks on Xiaomi 17 / Android 16 / HyperOS 3.0.303.0 / TalkBack (see `DEVICE_CHECKLIST.md`) — owner/device

## 4. Review follow-up

- [x] 4.1 Recheck generation, current prompt, visibility and microphone permission across delayed STT starts.
- [x] 4.2 Retire failed listeners and verify quiet timeout and stale consent handling in OverlayVoiceSessionTest.
- [x] 4.3 Add five stability runs and two final smoke runs to PR CI when the releasee2e suite changes. Stop on the first failure.
- [ ] 4.4 Check the updated device steps on Xiaomi with TalkBack.
