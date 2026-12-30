# Proposal — Enforced quality and startup budgets

## Why

Current CI builds and lints debug while release smoke runs separately. Performance trends and growth of accepted architecture debt are difficult to evaluate together.

## What Changes

- Block regressions against reviewed architecture, coverage and startup budgets and expose reproducible evidence for each decision.
- Trial passing and failing PR fixtures, missing reports and synthetic timing samples and verify release signing inputs remain untouched.

## Capabilities

### New Capabilities

- `release-quality` — Block regressions against reviewed architecture, coverage and startup budgets and expose reproducible evidence for each decision.

### Modified Capabilities



## Impact

Roadmap 24/24. Related implementation steps 07–09, 23. Wire dependency, Detekt, ktlint, coverage and safety checks into PR jobs while preserving signing and release smoke. Establish cold-start Macrobenchmark samples on a pinned device profile and enforce a reviewed median budget only after calibration.
