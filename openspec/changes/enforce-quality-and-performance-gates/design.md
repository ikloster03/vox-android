# Design — Enforced quality and startup budgets

## Context

Current CI builds and lints debug while release smoke runs separately. Performance trends and growth of accepted architecture debt are difficult to evaluate together. Related implementation steps 07–09, 23.

## Goals / Non-Goals

- Goal — Block regressions against reviewed architecture, coverage and startup budgets and expose reproducible evidence for each decision.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Wire dependency, Detekt, ktlint, coverage and safety checks into PR jobs while preserving signing and release smoke. Establish cold-start Macrobenchmark samples on a pinned device profile and enforce a reviewed median budget only after calibration.

## Risks / Trade-offs

Shared runners introduce noise. Separate calibration from enforcement, report sample counts and profile metadata and treat missing or incomparable runs as inconclusive pending rerun.

## Verification

Trial passing and failing PR fixtures, missing reports and synthetic timing samples and verify release signing inputs remain untouched. Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
