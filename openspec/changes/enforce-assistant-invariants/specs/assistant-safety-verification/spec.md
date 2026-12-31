# Spec Delta

## Purpose

MicLifecyclePolicyTest and ReleaseE2eSmokeTest exercise different parts of safety. A passing policy test alone cannot establish that the assistant respects a refusal. This capability defines the contract for assistant safety regression evidence.

Rule → test inventory: [`RULE_TEST_MAP.md`](../../RULE_TEST_MAP.md). Device TalkBack steps: [`DEVICE_CHECKLIST.md`](../../DEVICE_CHECKLIST.md).

## ADDED Requirements

### Requirement: Assistant safety regression evidence

Vox SHALL expose deterministic regression checks for consent, recipient identity, execution status and microphone shutdown with separate TalkBack evidence.

#### Scenario: A cancelled command is followed by a late recognition callback
- **WHEN** a cancelled or closed confirmation is followed by a late recognition callback on the production overlay STT path
- **THEN** the suite detects any tool invocation, microphone restart, extra LLM turn or completed Plan entry

#### Scenario: The recipient switches after lookup or the composer clears without proof
- **WHEN** the recipient switches after lookup or the composer clears without proof
- **THEN** the suite rejects an unverified success or a second blind send

#### Scenario: Deletion always requires confirmation
- **WHEN** the model requests `delete_plan_task`
- **THEN** the suite asserts confirmation is pending and the delete tool has not executed

#### Scenario: Execution status is never success without verification
- **WHEN** Send click succeeds but screen evidence does not verify the send
- **THEN** the suite reports an unconfirmed / non-success outcome and does not claim on-screen confirmation

### Requirement: Safety rule coverage map

Vox SHALL keep a documented map from each assistant safety rule to the JVM tests that already cover it, extending Release E2E only for cross-cutting gaps.

#### Scenario: Map references existing suites without duplication
- **WHEN** contributors review assistant safety coverage
- **THEN** `RULE_TEST_MAP.md` lists MicLifecyclePolicyTest, ConfirmationInputTest, ActionTransparencyTurnOutcomeTest, PlanRepository orphan recovery, PlanMutationDisambiguationTest, TelegramRecipientVerificationTest, TelegramSendClickPolicy / GoalTimestamp tests, and TelegramResumeNoBlindResendTest, and Release E2E compositions do not re-implement those unit matrices
