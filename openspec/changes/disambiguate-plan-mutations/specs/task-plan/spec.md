# Spec Delta

## ADDED Requirements

### Requirement: Stable Plan mutation targets

Vox SHALL bind Plan edits and deletion to a uniquely selected task and confirm deletion against that identity.

#### Scenario: «купить» matches two tasks
- **WHEN** «купить» matches two tasks
- **THEN** Vox offers distinguishable options and leaves both tasks untouched

#### Scenario: A confirmed task disappears and another task inherits its title
- **WHEN** a confirmed task disappears and another task inherits its title
- **THEN** the replacement is untouched and the user is told to select again
