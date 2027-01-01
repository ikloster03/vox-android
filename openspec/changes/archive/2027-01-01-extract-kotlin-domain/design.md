# Design — Platform-independent policy contracts

## Context

Core-agent has no direct Android imports yet relies on Android library modules. Pure rules currently require an Android-oriented build graph. Related implementation steps 06–07.

## Goals / Non-Goals

- Goal — Allow consumers to compile and exercise shared domain rules on a JVM without Android, storage, network or speech implementations.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Create :core-domain as a Kotlin JVM leaf and move typed identifiers, outcome values and deterministic policies behind stable contracts. Adapt persistence and tool DTOs at module boundaries and preserve external values.

## Risks / Trade-offs

Duplicating models invites drift. Move one owner at a time and verify mapping round trips before removing compatibility adapters.

## Verification

Inspect the resolved dependency graph and run JVM policy tests plus existing Android consumer compilation. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
