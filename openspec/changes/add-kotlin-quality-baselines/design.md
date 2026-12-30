# Design — Kotlin quality ratchet

## Context

Large orchestration classes already exist. Enabling all style rules globally would bury new complexity in historical findings. Related implementation steps 06.

## Goals / Non-Goals

- Goal — Reject new complexity and formatting violations while allowing explicitly inventoried legacy findings to be reduced.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Pin compatible Detekt and ktlint versions and publish per-rule source locations in CI. Separate Compose and DSL exceptions from ordinary Kotlin and keep baseline regeneration out of normal checks.

## Risks / Trade-offs

Line-number exceptions drift after formatting. Scope exemptions to stable identifiers and review baseline growth explicitly.

## Verification

Test an existing finding, a newly introduced nested branch, an invalid format and an unchanged Compose declaration. Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
