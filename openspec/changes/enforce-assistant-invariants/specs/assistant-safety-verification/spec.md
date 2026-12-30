# Spec Delta

## Purpose

MicLifecyclePolicyTest and ReleaseE2eSmokeTest exercise different parts of safety. A passing policy test alone cannot establish that the assistant respects a refusal. This capability defines the contract for assistant safety regression evidence.

## ADDED Requirements

### Requirement: Assistant safety regression evidence

Vox SHALL expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.

#### Scenario: A cancelled command is followed by a late recognition callback
- **WHEN** a cancelled command is followed by a late recognition callback
- **THEN** the suite detects any tool invocation, microphone restart or completed Plan entry

#### Scenario: The recipient switches after lookup or the composer clears without proof
- **WHEN** the recipient switches after lookup or the composer clears without proof
- **THEN** the suite rejects an unverified success or a second blind send
