# Proposal — Dependency fitness checks

## Why

Three app data files import presentation classes. Gradle cannot enforce package boundaries inside the same module.

## What Changes

- Reject new forbidden production dependencies and report the source, target and violated boundary in pull request checks.
- Exercise passing and failing Kotlin fixtures, a module cycle and accidental exclusion of all production sources.

## Capabilities

### New Capabilities

- `architecture-boundaries` — Reject new forbidden production dependencies and report the source, target and violated boundary in pull request checks.

### Modified Capabilities



## Impact

Roadmap 07/24. Related implementation steps 06. Use Konsist over the production source sets plus a Gradle project graph check for forbidden edges and cycles. Baseline only reviewed source-target pairs and require positive discovery counts for modules that exist.
