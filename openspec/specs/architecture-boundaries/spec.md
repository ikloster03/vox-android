# architecture-boundaries Specification

## Purpose

Three app data files import presentation classes. Gradle cannot enforce package boundaries inside the same module. This capability defines the contract for dependency fitness checks.

## Requirements

### Requirement: Dependency fitness checks

Vox SHALL reject new forbidden production dependencies and report the source, target and violated boundary in pull request checks.

#### Scenario: A new data file imports UI or a domain source imports Android
- **WHEN** a new data file imports UI or a domain source imports Android
- **THEN** the check fails even when a different legacy import is baselined

#### Scenario: A legacy dependency is removed
- **WHEN** a legacy dependency is removed
- **THEN** the obsolete exception is reported and cannot silently cover a new edge
