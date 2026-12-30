# Spec Delta

## ADDED Requirements

### Requirement: Unambiguous voice consent

Vox SHALL accept only explicit assent to a pending action and keep mixed or unclear replies from authorizing it.

#### Scenario: Deletion is pending and the user says «нет, не делай», «не подтверждаю» or “do not confirm”
- **WHEN** deletion is pending and the user says «нет, не делай», «не подтверждаю» or “do not confirm”
- **THEN** no tool runs and a clear refusal drops the pending request

#### Scenario: The user says «да, конечно» twice for one pending deletion
- **WHEN** the user says «да, конечно» twice for one pending deletion
- **THEN** only the first reply authorizes that deletion and a later reply cannot repeat it
