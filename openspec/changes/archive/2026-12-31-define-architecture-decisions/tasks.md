# Tasks — Reviewable architecture decisions

## 1. Contract

- [x] 1.1 Capture the case where a contributor adds an execution policy. Verify that the index identifies the domain owner, allowed dependency direction and intended fitness check.
- [x] 1.2 Cover the case where a decision is superseded. Verify that both records remain discoverable with the replacement and its rationale.

## 2. Implementation

- [x] 2.1 Create ADRs under docs/architecture for feature ownership, Clean Architecture Lite, MVVM/UDF, tactical DDD, DI scopes and coroutine safety.
- [x] 2.2 Link them from AGENTS.md and OpenSpec project context with status, alternatives, consequences and supersession links.

## 3. Acceptance

- [x] 3.1 Trace a Plan action and an accessibility service through the documented current and target graphs and check all relative links.
- [x] 3.2 Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.

## 4. Review

- [x] 4.1 Verify the Plan resume callback, persistence path, status vocabulary and service calls against Kotlin sources. Distinguish runtime calls from source dependencies.
- [x] 4.2 Check index coverage, inline file links and reciprocal, acyclic replacement history. Run negative regression tests in CI.
