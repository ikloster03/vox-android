# Tasks — Dependency fitness checks

## 1. Contract

- [x] 1.1 Capture the case where a new data file imports UI or a domain source imports Android. Verify that the check fails even when a different legacy import is baselined.
- [x] 1.2 Cover the case where a legacy dependency is removed. Verify that the obsolete exception is reported and cannot silently cover a new edge.

## 2. Implementation

- [x] 2.1 Use Konsist over the production source sets plus a Gradle project graph check for forbidden edges and cycles.
- [x] 2.2 Baseline only reviewed source-target pairs and require positive discovery counts for modules that exist.

## 3. Acceptance

- [x] 3.1 Exercise passing and failing Kotlin fixtures, a module cycle and accidental exclusion of all production sources.
- [x] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
