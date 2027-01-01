# domain-isolation Specification

## Purpose

Keep task identity, Plan status and tool outcomes in a Kotlin/JVM module so consumers can test domain policies without Android or provider implementations.

## Requirements
### Requirement: Platform-independent policy contracts

Vox SHALL allow consumers to compile and exercise shared domain rules on a JVM without Android, storage, network or speech implementations.

#### Scenario: A consumer tests consent or Plan transition rules on a plain JVM
- **WHEN** a consumer tests consent or Plan transition rules on a plain JVM
- **THEN** the domain artifact resolves without an Android runtime or provider implementation

#### Scenario: An existing task identifier crosses the storage boundary
- **WHEN** an existing task identifier crosses the storage boundary
- **THEN** its identity and supported status survive a round trip unchanged
