# Tasks — Presentation-independent device gateways

## 1. Contract

- [x] 1.1 Capture the case where self-check requests its destination with an attached host. Verify that the host opens the existing self-check route once with unchanged arguments.
- [x] 1.2 Cover the case where a recipe reports progress after detachment. Verify that the operation stays safe and a detached host receives no callback.

## 2. Implementation

- [x] 2.1 Define narrow destination and progress ports at the consuming boundary and implement them in app wiring.
- [x] 2.2 Migrate the three existing reverse imports and remove their architecture exceptions.

## 3. Acceptance

- [x] 3.1 Run gateway fakes for attached and missing hosts, assert Explorer navigation parity and verify no data-to-UI imports remain.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
