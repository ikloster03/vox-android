# Tasks — Kotlin quality ratchet

## 1. Contract

- [ ] 1.1 Capture the case where a contributor adds a complex method beside a known violation. Verify that CI identifies the new method and blocks the change.
- [ ] 1.2 Cover the case where a contributor fixes a legacy finding. Verify that the exemption can be removed without reformatting unrelated sources.

## 2. Implementation

- [ ] 2.1 Pin compatible Detekt and ktlint versions and publish per-rule source locations in CI.
- [ ] 2.2 Separate Compose and DSL exceptions from ordinary Kotlin and keep baseline regeneration out of normal checks.

## 3. Acceptance

- [ ] 3.1 Test an existing finding, a newly introduced nested branch, an invalid format and an unchanged Compose declaration.
- [ ] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
