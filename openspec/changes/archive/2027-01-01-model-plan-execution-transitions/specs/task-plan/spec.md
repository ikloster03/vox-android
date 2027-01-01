# Spec Delta

## ADDED Requirements

### Requirement: Legal Plan execution transitions

Vox SHALL enforce one legal transition per run event and preserve stable Plan identity across pause, restart and resume.

#### Scenario: A prior run reports success after cancellation or a newer resume
- **WHEN** a prior run reports success after cancellation or a newer resume
- **THEN** the stale event cannot complete the current task or resurrect the cancelled run

#### Scenario: The process restarts during execution and the user resumes
- **WHEN** the process restarts during execution and the user resumes
- **THEN** the same task is paused then resumed with its original instruction and one copy of step context
