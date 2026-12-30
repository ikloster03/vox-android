# Tasks — Enforced quality and startup budgets

## 1. Contract

- [ ] 1.1 Capture the case where a pull request expands an unapproved baseline or drops below a reviewed coverage floor. Verify that the relevant check fails and links the offending rule or package report.
- [ ] 1.2 Cover the case where comparable cold-start samples exceed the accepted median budget after a bounded rerun. Verify that the performance gate blocks promotion and publishes both runs with the reference profile.

## 2. Implementation

- [ ] 2.1 Wire dependency, Detekt, ktlint, coverage and safety checks into PR jobs while preserving signing and release smoke.
- [ ] 2.2 Establish cold-start Macrobenchmark samples on a pinned device profile and enforce a reviewed median budget only after calibration.

## 3. Acceptance

- [ ] 3.1 Trial passing and failing PR fixtures, missing reports and synthetic timing samples and verify release signing inputs remain untouched.
- [ ] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
