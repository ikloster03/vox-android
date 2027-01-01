# Tasks — Kotlin quality ratchet

## 1. Contract

- [x] 1.1 Capture the case where a contributor adds a complex method beside a known violation. Verify that CI identifies the new method and blocks the change.
- [x] 1.2 Cover the case where a contributor fixes a legacy finding. Verify that the exemption can be removed without reformatting unrelated sources.

## 2. Implementation

- [x] 2.1 Pin compatible Detekt and ktlint versions and publish per-rule source locations in CI.
- [x] 2.2 Separate Compose and DSL exceptions from ordinary Kotlin and keep baseline regeneration out of normal checks.

## 3. Acceptance

- [x] 3.1 Test an existing finding, a newly introduced nested branch, an invalid format and an unchanged Compose declaration.
- [x] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.

## 4. Review

- [x] 4.1 Distinguish CLI launch errors from actual ktlint findings and check the Compose fixture with both tools.
- [x] 4.2 Remove only the named legacy exemption and snapshot the unrelated source before running the check.
- [x] 4.3 Track CLI classpaths as Gradle inputs and continue independent analysis tasks after findings.
