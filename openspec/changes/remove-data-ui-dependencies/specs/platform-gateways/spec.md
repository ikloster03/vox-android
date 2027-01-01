# Spec Delta

## Purpose

AndroidActionRecipeDeviceGateway depends on ActionTransparencyCoordinator. AppExplorerSession and AndroidSelfCheckDeps refer to screen routes directly. This capability defines the contract for presentation-independent device gateways.

## ADDED Requirements

### Requirement: Presentation-independent device gateways

Vox SHALL allow automation and self-check consumers to request navigation and report progress without importing UI types.

#### Scenario: Self-check requests its destination with an attached host
- **WHEN** self-check requests its destination with an attached host
- **THEN** the host opens the existing self-check route once with unchanged arguments

#### Scenario: A recipe reports progress after detachment
- **WHEN** a recipe reports progress after detachment
- **THEN** the operation stays safe and a detached host receives no callback
