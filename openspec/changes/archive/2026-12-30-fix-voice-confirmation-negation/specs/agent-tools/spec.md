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

#### Scenario: Mixed or qualified reply
- **WHEN** voice or typed input says «да, не надо», «да, только не удаляй» or “yes, do not confirm”
- **THEN** Vox runs no tool and repeats the pending summary for clarification

#### Scenario: Polite refusal
- **WHEN** the user says “no”, “no thanks” or «пожалуйста, отмена»
- **THEN** Vox drops the request and a later affirmative cannot revive it

#### Scenario: Racing replies
- **WHEN** two replies target the same pending action concurrently
- **THEN** at most one reply can authorize execution and neither can approve a replacement request

#### Scenario: Explicit session end
- **WHEN** the user dismisses the assistant or presses Stop while a request is pending
- **THEN** the request and its UI prompt are cleared and delayed speech cannot approve it in a subsequent session

#### Scenario: Ordinary turn
- **WHEN** no action is pending and the user says «Выполни поиск в Telegram»
- **THEN** the command follows ordinary task tracking and history handling
