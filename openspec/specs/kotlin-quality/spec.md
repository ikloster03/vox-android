# kotlin-quality Specification

## Purpose

Large orchestration classes already exist. Enabling all style rules globally would bury new complexity in historical findings. This capability defines the contract for kotlin quality ratchet.

## Requirements

### Requirement: Kotlin quality ratchet

Vox SHALL reject new complexity and formatting violations while allowing explicitly inventoried legacy findings to be reduced.

#### Scenario: A contributor adds a complex method beside a known violation
- **WHEN** a contributor adds a complex method beside a known violation
- **THEN** CI identifies the new method and blocks the change

#### Scenario: A contributor fixes a legacy finding
- **WHEN** a contributor fixes a legacy finding
- **THEN** the exemption can be removed without reformatting unrelated sources
