# Spec Delta

## Purpose

Core-agent has no direct Android imports yet relies on Android library modules. Pure rules currently require an Android-oriented build graph. This capability defines the contract for platform-independent policy contracts.

## ADDED Requirements

### Requirement: Platform-independent policy contracts

Vox SHALL allow consumers to compile and exercise shared domain rules on a JVM without Android, storage, network or speech implementations.

#### Scenario: A consumer tests consent or Plan transition rules on a plain JVM
- **WHEN** a consumer tests consent or Plan transition rules on a plain JVM
- **THEN** the domain artifact resolves without an Android runtime or provider implementation

#### Scenario: An existing task identifier crosses the storage boundary
- **WHEN** an existing task identifier crosses the storage boundary
- **THEN** its identity and supported status survive a round trip unchanged
