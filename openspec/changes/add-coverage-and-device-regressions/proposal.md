# Proposal — Domain coverage and Android regression evidence

## Why

JVM policy tests cannot observe SQLite lifecycle or Android host recreation. Coverage totals can conceal missing branches in consent and execution rules.

## What Changes

- Publish scoped domain coverage and separately report instrumented storage and lifecycle outcomes with explicit missing evidence.
- Inspect Kover XML and HTML against a known uncovered fixture and run clean-install, reopen and recreation Android tests on a supported API.

## Capabilities

### New Capabilities

- `regression-evidence` — Publish scoped domain coverage and separately report instrumented storage and lifecycle outcomes with explicit missing evidence.

### Modified Capabilities



## Impact

Roadmap 23/24. Related implementation steps 09, 14, 19–22. Pin Kover and report safety and transition packages separately with generated bindings excluded by reviewed patterns. Add isolated Android fixtures for database reopen, activity recreation and service teardown using fake device actions.
