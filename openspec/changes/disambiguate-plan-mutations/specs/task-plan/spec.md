# Spec Delta

## ADDED Requirements

### Requirement: Stable Plan mutation targets

Vox SHALL bind Plan edits, deletion, and labeled resume to a uniquely selected
task and SHALL confirm deletion against that identity.

#### Scenario: «купить» matches two tasks
- **WHEN** «купить» matches two tasks
- **THEN** Vox offers distinguishable options and leaves both tasks untouched

#### Scenario: A confirmed task disappears and another task inherits its title
- **WHEN** a confirmed task disappears and another task inherits its title
- **THEN** the replacement is untouched and the user is told to select again

### Requirement: Exact-id Plan mutations with typed lookup

Plan mutations SHALL accept an exact task id only. Fuzzy matching SHALL be a
separate read-only lookup that returns unique, ambiguous (with candidates), not
found, or store unreadable — never a silent first match.

#### Scenario: Ambiguous label does not mutate
- **WHEN** a spoken label matches more than one Plan task
- **THEN** lookup returns ambiguous candidates and no edit or delete commits

### Requirement: Consent-bound Plan deletion

Deletion confirmation (voice and UI) SHALL name the resolved task and SHALL
carry the selected id plus the displayed title/details through execution. Under
the repository lock Vox SHALL recheck that the id still exists and that
title/details have not materially changed, otherwise change nothing and ask the
user to select again. Status-only or timestamp updates SHALL NOT count as a
material change.

#### Scenario: Rename between prompt and yes is stale
- **WHEN** the user confirms delete after the target title was renamed
- **THEN** Vox changes nothing and asks the user to select again

#### Scenario: Status-only change still deletes
- **WHEN** only the Plan status changed between prompt and yes
- **THEN** Vox deletes the consented id

### Requirement: Ambiguous labeled resume asks

An ambiguous label for `resume_plan_task` SHALL ask for clarification instead of
resuming the wrong task. Resume without a label (latest paused) SHALL stay
unchanged. Ambiguous, stale, and not-found results MUST NOT be reported or
stored as a completed turn and MUST NOT create a second Plan entry or a learned
recipe.

#### Scenario: Ambiguous resume asks instead of guessing
- **WHEN** the model calls `resume_plan_task` with a label that matches more than one resumable task
- **THEN** Vox asks for clarification, resumes nothing, and leaves every matching task unchanged

#### Scenario: Resume without a label keeps latest paused
- **WHEN** the model calls `resume_plan_task` without `id_or_title`
- **THEN** Vox resumes the latest paused task as before
