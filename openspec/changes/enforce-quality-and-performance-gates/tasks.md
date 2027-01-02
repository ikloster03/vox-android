# Tasks — Enforced quality and startup budgets

## 1. Contract

- [x] 1.1 Capture the case where a pull request expands an unapproved baseline or drops below a reviewed coverage floor. Verify that the relevant check fails and links the offending rule or package report.
- [x] 1.2 Cover the case where comparable cold-start samples exceed the accepted median budget after a bounded rerun. Verify that the performance gate blocks promotion and publishes both runs with the reference profile.

## 2. Implementation

- [x] 2.1 Wire dependency, Detekt, ktlint, coverage and safety checks into PR jobs while preserving signing and release smoke.
- [ ] 2.2 Establish cold-start Macrobenchmark samples on a pinned device profile and enforce a reviewed median budget only after calibration.

## 3. Acceptance

- [x] 3.1 Trial passing and failing PR fixtures, missing reports and synthetic timing samples and verify release signing inputs remain untouched.
- [x] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.

## Calibration evidence

[First API 35 measurement](https://github.com/ikloster03/vox-android/actions/runs/53325210490/job/165142874287)
recorded ten comparable cold launches with a median time to initial display of
2658.22 ms. The emulator image was
`google/sdk_gphone64_x86_64/emu64xa:15/AE3A.240806.043/12960925:userdebug/dev-keys`.
Keep the latency limit pending review of additional independent samples as described
in docs/quality-gates.md. Both missing evidence and repeated over-budget fixtures
were verified to block the gate.
