# Tasks — Platform-independent policy contracts

## 1. Contract

- [x] 1.1 Capture the case where a consumer tests consent or Plan transition rules on a plain JVM. Verify that the domain artifact resolves without an Android runtime or provider implementation.
- [x] 1.2 Cover the case where an existing task identifier crosses the storage boundary. Verify that its identity and supported status survive a round trip unchanged.

## 2. Implementation

- [x] 2.1 Create :core-domain as a Kotlin JVM leaf and move typed identifiers, outcome values and deterministic policies behind stable contracts.
- [x] 2.2 Adapt persistence and tool DTOs at module boundaries and preserve external values.

## 3. Acceptance

- [ ] 3.1 Inspect the resolved dependency graph and run JVM policy tests plus existing Android consumer compilation.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
