# platform-gateways Specification

## Purpose

Allow Self-Check, App Explorer and recipe execution to request navigation or report progress through ports while app wiring owns the UI routes and host lifecycle.

## Requirements
### Requirement: Presentation-independent device gateways

Vox SHALL allow automation and self-check consumers to request navigation and report progress without importing UI types.

#### Scenario: Self-check requests its destination with an attached host
- **WHEN** self-check requests its destination with an attached host
- **THEN** the host opens the existing self-check route once with unchanged arguments

#### Scenario: A recipe reports progress after detachment
- **WHEN** a recipe reports progress after detachment
- **THEN** the operation stays safe and a detached host receives no callback
