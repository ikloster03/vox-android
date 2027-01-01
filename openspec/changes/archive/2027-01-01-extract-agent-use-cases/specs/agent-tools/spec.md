# Spec Delta

## ADDED Requirements

### Requirement: Stable tool dispatch contracts

Vox SHALL preserve public tool schemas, authorization, execution budgets and result semantics across independently registered tool groups.

#### Scenario: The same mocked provider requests a sensitive tool before and after extraction
- **WHEN** the same mocked provider requests a sensitive tool before and after extraction
- **THEN** both paths expose the same arguments, prompt once and produce identical verified outcomes

#### Scenario: Two groups register the same tool name
- **WHEN** two groups register the same tool name
- **THEN** assembly fails with the duplicate name before either handler runs
