# Tasks — Domain coverage and Android regression evidence

## 1. Contract

- [x] 1.1 Capture the case where a critical authorization branch lacks coverage. Verify that the report identifies the affected policy and uncovered branch without generated classes masking it.
- [x] 1.2 Cover the case where an instrumented run loses its device before completion. Verify that CI records missing evidence and cannot represent that run as passed.

## 2. Implementation

- [x] 2.1 Pin Kover and report safety and transition packages separately with generated bindings excluded by reviewed patterns.
- [x] 2.2 Add isolated Android fixtures for database reopen, activity recreation and service teardown using fake device actions.

## 3. Acceptance

- [x] 3.1 Inspect Kover XML and HTML against a known uncovered fixture and run clean-install, reopen and recreation Android tests on a supported API.
- [x] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.

API 35 CI run [53324909403](https://github.com/ikloster03/vox-android/actions/runs/53324909403) passed all four instrumented cases. The pre-change test fixture reproduced partial HTML lines and XML misses at ActionSafety.kt lines 15, 16 and 40.
