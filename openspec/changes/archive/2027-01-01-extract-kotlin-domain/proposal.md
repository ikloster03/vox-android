# Proposal — Platform-independent policy contracts

## Why

Core-agent has no direct Android imports yet relies on Android library modules. Pure rules currently require an Android-oriented build graph.

## What Changes

- Allow consumers to compile and exercise shared domain rules on a JVM without Android, storage, network or speech implementations.
- Inspect the resolved dependency graph and run JVM policy tests plus existing Android consumer compilation.

## Capabilities

### New Capabilities

- `domain-isolation` — Allow consumers to compile and exercise shared domain rules on a JVM without Android, storage, network or speech implementations.

### Modified Capabilities



## Impact

Roadmap 12/24. Related implementation steps 06–07. Create :core-domain as a Kotlin JVM leaf and move typed identifiers, outcome values and deterministic policies behind stable contracts. Adapt persistence and tool DTOs at module boundaries and preserve external values.
