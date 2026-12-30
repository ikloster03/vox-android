# Spec Delta

## ADDED Requirements

### Requirement: Telegram recipient verification

Vox SHALL require unique recipient evidence in the active Telegram window before entering text and before every send attempt.

#### Scenario: Two chats match «Мама» or that name appears only in a bubble
- **WHEN** two chats match «Мама» or that name appears only in a bubble
- **THEN** Vox requests clarification without writing a draft or pressing Send

#### Scenario: A different chat becomes active after text entry but before Send
- **WHEN** a different chat becomes active after text entry but before Send
- **THEN** Vox aborts without sending or retrying there and reports the unverified result

#### Scenario: An unrelated chat is visible without an intended recipient
- **WHEN** a Telegram composer or Send control is targeted with no nonblank recipient from the current request
- **THEN** Vox refuses the action and asks for the intended chat even if a single header is visible
- **AND** neither a saved recipe nor a prior turn supplies authorization

#### Scenario: Send appears after the active chat changes
- **WHEN** a different chat becomes visible while polling on the first attempt or retry
- **THEN** Vox rejects the new control without tapping cached bounds or initiating another recovery

#### Scenario: Non-message input
- **WHEN** a user searches in an identified Telegram search field or types in another application
- **THEN** the Telegram recipient rule does not require an open recipient for that input
