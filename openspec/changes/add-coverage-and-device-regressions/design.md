# Design — Domain coverage and Android regression evidence

## Context

JVM policy tests cannot observe SQLite lifecycle or Android host recreation. Coverage totals can conceal missing branches in consent and execution rules. Related implementation steps 09, 14, 19–22.

## Goals / Non-Goals

- Goal — Publish scoped domain coverage and separately report instrumented storage and lifecycle outcomes with explicit missing evidence.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Pin Kover and report safety and transition packages separately with generated bindings excluded by reviewed patterns. Add isolated Android fixtures for database reopen, activity recreation and service teardown using fake device actions.

## Risks / Trade-offs

Device availability varies. Record skipped runs explicitly and retain physical TalkBack checks separately from emulator results.

## Verification

Inspect Kover XML and HTML against a known uncovered fixture and run clean-install, reopen and recreation Android tests on a supported API. Check the review workflow on a clean checkout and a failing fixture. Record commands and expected diagnostics.
