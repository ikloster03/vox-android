# Design — Consistent application bindings

## Context

VoxApp manually creates stores, bridges and providers through many lateinit properties. Partial migration could create multiple writers to the same database. Related implementation steps 11, 13.

## Goals / Non-Goals

- Goal — Provide one consistent application dependency graph across startup, services and screens with replaceable test bindings.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Introduce Hilt using compatible pinned plugins and constructor injection for repositories, providers and dispatchers. Migrate VoxApp in slices and route temporary accessors to the same application instances.

## Risks / Trade-offs

Early service entry may precede an activity. Verify service-first startup and keep activity and session references out of process bindings.

## Verification

Compile debug and release graphs and verify singleton identity, fake injection and a cold service launch. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
