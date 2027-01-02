# Spec Delta

## Purpose

JVM policy tests cannot observe SQLite lifecycle or Android host recreation. Coverage totals can conceal missing branches in consent and execution rules. This capability defines the contract for domain coverage and android regression evidence.

## ADDED Requirements

### Requirement: Domain coverage and Android regression evidence

Vox SHALL publish scoped domain coverage and separately report instrumented storage and lifecycle outcomes with explicit missing evidence.

#### Scenario: A critical authorization branch lacks coverage
- **WHEN** a critical authorization branch lacks coverage
- **THEN** the report identifies the affected policy and uncovered branch without generated classes masking it

#### Scenario: An instrumented run loses its device before completion
- **WHEN** an instrumented run loses its device before completion
- **THEN** CI records missing evidence and cannot represent that run as passed
