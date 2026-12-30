# Spec Delta

## Purpose

Current CI builds and lints debug while release smoke runs separately. Performance trends and growth of accepted architecture debt are difficult to evaluate together. This capability defines the contract for enforced quality and startup budgets.

## ADDED Requirements

### Requirement: Enforced quality and startup budgets

Vox SHALL block regressions against reviewed architecture, coverage and startup budgets and expose reproducible evidence for each decision.

#### Scenario: A pull request expands an unapproved baseline or drops below a reviewed coverage floor
- **WHEN** a pull request expands an unapproved baseline or drops below a reviewed coverage floor
- **THEN** the relevant check fails and links the offending rule or package report

#### Scenario: Comparable cold-start samples exceed the accepted median budget after a bounded rerun
- **WHEN** comparable cold-start samples exceed the accepted median budget after a bounded rerun
- **THEN** the performance gate blocks promotion and publishes both runs with the reference profile
