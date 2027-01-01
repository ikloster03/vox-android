# Proposal — Presentation-independent device gateways

## Why

AndroidActionRecipeDeviceGateway depends on ActionTransparencyCoordinator. AppExplorerSession and AndroidSelfCheckDeps refer to screen routes directly.

## What Changes

- Allow automation and self-check consumers to request navigation and report progress without importing UI types.
- Run gateway fakes for attached and missing hosts, assert Explorer navigation parity and verify no data-to-UI imports remain.

## Capabilities

### New Capabilities

- `platform-gateways` — Allow automation and self-check consumers to request navigation and report progress without importing UI types.

### Modified Capabilities



## Impact

Roadmap 13/24. Related implementation steps 12. Define narrow destination and progress ports at the consuming boundary and implement them in app wiring. Migrate the three existing reverse imports and remove their architecture exceptions.
