# Tasks — Assistant safety regression evidence

## 1. Contract

- [ ] 1.1 Capture the case where a cancelled command is followed by a late recognition callback. Verify that the suite detects any tool invocation, microphone restart or completed Plan entry.
- [ ] 1.2 Cover the case where the recipient switches after lookup or the composer clears without proof. Verify that the suite rejects an unverified success or a second blind send.

## 2. Implementation

- [ ] 2.1 Map safety rules to existing JVM tests and extend releasee2e with controlled clocks, fake tools and recorded node trees.
- [ ] 2.2 Keep TalkBack focus and overlay visibility on the physical-device checklist.

## 3. Acceptance

- [ ] 3.1 Run the suite twice offline and demonstrate failures with deliberately incorrect fake outcomes, then document TalkBack focus checks.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
