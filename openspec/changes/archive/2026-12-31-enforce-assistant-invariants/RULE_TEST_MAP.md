# Safety rule → JVM test map

Maps product safety invariants to the JVM suites that already cover them.
Release E2E (`ReleaseE2eSmokeTest`) adds cross-cutting compositions; it does
**not** duplicate focused unit coverage.

| Safety rule | Existing JVM coverage | Release E2E composition |
| --- | --- | --- |
| Mic listens only while assistant open + entering a task; stop invalidates late STT | `MicLifecyclePolicyTest`; `OverlayVoiceSessionTest` (agent confirm while listening + STT error keeps confirm; typing after confirm listen drops late callback / no auto-listen; clarification/completion clears confirm) | `AssistantSafetyLateSttE2eTest` drives `OverlayVoiceSession` → `SttListenGate` → `AgentSessionController` |
| Voice confirmation negation (veto / double-yes) | `ConfirmationInputTest` (`voiceAndTypedRepliesKeepTheFullPhraseUntilResolution`, `eitherInputRetiresTheListenerBeforeALateFinal`, `closingTheSessionDropsPendingConsentAndLateSpeech`) | Same cancelled+late STT case + `assistantSafety_deleteAlwaysRequiresConfirmation` |
| Turn outcomes drive Plan status (Completed / Rejected / Failed / NeedsInput) | `ActionTransparencyTurnOutcomeTest`; E2E `turnOutcomes_success_reject_failure_exhausted_local` | Cancelled+late STT asserts Plan ≠ COMPLETED |
| Plan persistence + orphaned `IN_PROGRESS` → `PAUSED` on reload | `PlanRepositoryTest.orphanedInProgress_recoveredToPausedOnReload`; `ActionTransparencyPlanPersistTest` | Referenced only (no duplicate) |
| Plan mutation disambiguation (delete targets) | `PlanMutationDisambiguationTest`; `PlanLookupDisambiguationTest` | `assistantSafety_deleteAlwaysRequiresConfirmation` (sensitivity + confirm gate) |
| Telegram recipient verification (ambiguous / switch / bubble-only) | `TelegramRecipientVerificationTest` (`openChatSwitchedAfterDraft_beforeSend_isMismatch`, …) | `assistantSafety_recipientSwitchOrUnclearedComposer_rejectsUnverifiedAndBlocksBlindResend` |
| Telegram send goal verification (composer + timestamp window) | `TelegramSendClickPolicyTest`; `TelegramSendGoalTimestampTest` | Same recipient/composer E2E case (controlled clock + recorded nodes) |
| No blind Telegram resend after unconfirmed send | `TelegramResumeNoBlindResendTest` | Same E2E case asserts second Send blocked via `TelegramUiSendDecision.blockUiSendIfNeeded` |
| Delete always asks for confirmation | `PlanMutationDisambiguationTest` (SENSITIVE); E2E `planTools_sensitivityAndSpeechFormatting` | `assistantSafety_deleteAlwaysRequiresConfirmation` (pending confirm, tool not run) |
| Execution status never success without verification | `TelegramUiSendDecision` paths in `TelegramResumeNoBlindResendTest`; `TelegramSendClickPolicy.sendLooksSuccessful` | Composer-empty-without-proof + unverified Achieved rejection in E2E |

## Gaps filled by this change

1. Production-path refuse/close → late STT → Plan/mic/tool/LLM counts (`OverlayVoiceSession` seam; overlay Compose stays a UI wrapper).
2. Mic-lifecycle flags (`awaitingVoiceConfirmation`, `autoListenAfterTts`, `lastHandledSpeakDoneSeq`) owned solely by `OverlayVoiceSession` (no Compose duplicate).
3. Recipient switch + empty-composer-without-proof + blind-resend block composed with controlled clocks in Release E2E.
4. Documented TalkBack / overlay physical-device checklist with safe test-data names (incl. mic after typing during confirmation).
5. `OverlayVoiceSessionTest` verifies delayed start cancellation, lost permission, resolved prompts, quiet timeout and rejection of stale consent after an error.

## Not duplicated here

Orphan recovery, focused recipient gate matrices, and goal-timestamp edge tables stay in their unit suites above.
