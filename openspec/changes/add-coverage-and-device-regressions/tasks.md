# Tasks — Domain coverage and Android regression evidence

## 1. Contract

- [ ] 1.1 Capture the case where a critical authorization branch lacks coverage. Verify that the report identifies the affected policy and uncovered branch without generated classes masking it.
- [ ] 1.2 Cover the case where an instrumented run loses its device before completion. Verify that CI records missing evidence and cannot represent that run as passed.

## 2. Implementation

- [ ] 2.1 Pin Kover and report safety and transition packages separately with generated bindings excluded by reviewed patterns.
- [ ] 2.2 Add isolated Android fixtures for database reopen, activity recreation and service teardown using fake device actions.

## 3. Acceptance

- [ ] 3.1 Inspect Kover XML and HTML against a known uncovered fixture and run clean-install, reopen and recreation Android tests on a supported API.
- [ ] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
