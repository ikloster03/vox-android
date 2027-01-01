# Spec Delta

## Purpose

VoxApp manually creates stores, bridges and providers through many lateinit properties. Partial migration could create multiple writers to the same database. This capability defines the contract for consistent application bindings.

## ADDED Requirements

### Requirement: Consistent application bindings

Vox SHALL provide one consistent application dependency graph across startup, services and screens with replaceable test bindings.

#### Scenario: An accessibility service starts before any activity
- **WHEN** an accessibility service starts before any activity
- **THEN** it resolves required bindings and later screens observe the same committed data

#### Scenario: Tests replace network and speech dependencies
- **WHEN** tests replace network and speech dependencies
- **THEN** the application graph resolves without opening a real microphone or sending network requests
