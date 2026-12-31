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
- [x] 3.3 Gradle fitness tasks declare inputs (scripts / baseline / graph / scanned `src/main`) so a local rerun without clean cannot stay stale after a new forbidden import or edge; proof recorded in `docs/architecture/fixtures/fitness/README.md`.
- [x] 3.4 Scan both source roots for all product modules, identify domain packages independently of directories and allow a pure domain to activate the rule.
- [x] 3.5 Reject malformed baseline records and test real discovery on empty and mixed source roots.
