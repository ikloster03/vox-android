# Proposal — Consistent application bindings

## Why

VoxApp manually creates stores, bridges and providers through many lateinit properties. Partial migration could create multiple writers to the same database.

## What Changes

- Provide one consistent application dependency graph across startup, services and screens with replaceable test bindings.
- Compile debug and release graphs and verify singleton identity, fake injection and a cold service launch.

## Capabilities

### New Capabilities

- `application-wiring` — Provide one consistent application dependency graph across startup, services and screens with replaceable test bindings.

### Modified Capabilities



## Impact

Roadmap 17/24. Related implementation steps 11, 13. Introduce Hilt using compatible pinned plugins and constructor injection for repositories, providers and dispatchers. Migrate VoxApp in slices and route temporary accessors to the same application instances.
