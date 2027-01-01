# Spec Delta

## ADDED Requirements

### Requirement: Shared action authorization

Vox SHALL apply the same consent rules across voice, text and resumed actions and bind approval to one immutable action target.

#### Scenario: A project deletion follows explicit app selection
- **WHEN** a project deletion follows explicit app selection
- **THEN** Vox still asks for deletion confirmation and rejects consent for a changed target

#### Scenario: A normal message names a channel or has a configured default
- **WHEN** a normal message names a channel or has a configured default
- **THEN** Vox uses that channel without redundant confirmation while a missing default triggers clarification
