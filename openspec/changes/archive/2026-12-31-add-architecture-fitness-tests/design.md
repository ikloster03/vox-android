# Design — Dependency fitness checks

## Context

Three app data files import presentation classes. Gradle cannot enforce package boundaries inside the same module. Related implementation steps 06.

## Goals / Non-Goals

- Goal — Reject new forbidden production dependencies and report the source, target and violated boundary in pull request checks.
- Scope — preserve unrelated Vox behavior and existing user data. Implementation authorized by the owner for OpenSpec apply on PR #89.

## Decisions

Use Konsist over the production source sets plus a Gradle project graph check for forbidden edges and cycles. Baseline only reviewed source-target pairs and require positive discovery counts for modules that exist.

## Risks / Trade-offs

A package rename can silently empty the scan. Verify fixtures for aliases and empty roots and activate the pure Kotlin rule as soon as core-domain exists.

## Verification

Exercise passing and failing Kotlin fixtures, a module cycle and accidental exclusion of all production sources. Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
