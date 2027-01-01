# Tasks — Consistent application bindings

## 1. Contract

- [x] 1.1 Capture the case where an accessibility service starts before any activity. Verify that it resolves required bindings and later screens observe the same committed data.
- [x] 1.2 Cover the case where tests replace network and speech dependencies. Verify that the application graph resolves without opening a real microphone or sending network requests.

## 2. Implementation

- [x] 2.1 Introduce Hilt using compatible pinned plugins and constructor injection for repositories, providers and dispatchers.
- [x] 2.2 Migrate VoxApp in slices and route temporary accessors to the same application instances.

## 3. Acceptance

- [ ] 3.1 Compile debug and release graphs and verify singleton identity, fake injection and a cold service launch.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
