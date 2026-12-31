# Proposal — Kotlin quality ratchet

## Why

Large orchestration classes already exist. Enabling all style rules globally would bury new complexity in historical findings.

## What Changes

- Reject new complexity and formatting violations while allowing explicitly inventoried legacy findings to be reduced.
- Test an existing finding, a newly introduced nested branch, an invalid format and an unchanged Compose declaration.

## Capabilities

### New Capabilities

- `kotlin-quality` — Reject new complexity and formatting violations while allowing explicitly inventoried legacy findings to be reduced.

### Modified Capabilities



## Impact

Roadmap 08/24. Related implementation steps 06. Pin compatible Detekt and ktlint versions and publish per-rule source locations in CI. Separate Compose and DSL exceptions from ordinary Kotlin and keep baseline regeneration out of normal checks.
