# Design — Presentation-independent device gateways

## Context

AndroidActionRecipeDeviceGateway depends on ActionTransparencyCoordinator. AppExplorerSession and AndroidSelfCheckDeps refer to screen routes directly. Related implementation steps 12.

## Goals / Non-Goals

- Goal — Allow automation and self-check consumers to request navigation and report progress without importing UI types.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Define narrow destination and progress ports at the consuming boundary and implement them in app wiring. Migrate the three existing reverse imports and remove their architecture exceptions.

## Risks / Trade-offs

An absent UI host may lose feedback. Return explicit unavailable results and avoid holding activities in long-lived objects.

## Verification

Run gateway fakes for attached and missing hosts, assert Explorer navigation parity and verify no data-to-UI imports remain. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
