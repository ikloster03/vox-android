# architecture-governance Specification

## Purpose

AGENTS.md records product safeguards while the module map omits core-data. Contributors lack a shared rule for placing new policy and state. This capability defines the contract for reviewable architecture decisions.

## Requirements

### Requirement: Reviewable architecture decisions

Vox SHALL provide a versioned decision index that distinguishes current dependencies from proposed boundaries and links each rule to its verification.

#### Scenario: A contributor adds an execution policy
- **WHEN** a contributor adds an execution policy
- **THEN** the index identifies the domain owner, allowed dependency direction and intended fitness check

#### Scenario: A decision is superseded
- **WHEN** a decision is superseded
- **THEN** both records remain discoverable with the replacement and its rationale
