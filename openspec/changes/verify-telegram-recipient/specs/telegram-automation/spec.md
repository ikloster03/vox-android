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
