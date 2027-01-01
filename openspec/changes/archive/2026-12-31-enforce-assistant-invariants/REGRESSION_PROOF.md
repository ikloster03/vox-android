# Regression proof — deliberate wrong outcomes

Broken variants were **not** committed. Each case temporarily inverted one assertion,
ran the single test, recorded the failure, then restored the file.

Environment: JDK 17, Android SDK 35, `./gradlew :app:testDebugUnitTest --tests '…'`.

## Case 1 — cancelled + late STT (production wiring)

**Wrong outcome:** `OverlayVoiceSession` skips listen-generation invalidation and
delivers the stale recognizer final into `AgentSessionController`. Broken
variant was **not** committed.

```bash
./gradlew :app:testDebugUnitTest \
  --tests 'ru.vox.assistant.releasee2e.AssistantSafetyLateSttE2eTest.assistantSafety_cancelledThenLateStt_noToolNoMicNoCompletedPlan'
```

**Failing output:**

```
AssistantSafetyLateSttE2eTest > assistantSafety_cancelledThenLateStt_noToolNoMicNoCompletedPlan FAILED
    java.lang.AssertionError: expected:<1> but was:<2>
BUILD FAILED
```

The extra LLM turn is the late «да» reaching the session after refuse.

## Case 2 — recipient switch / uncleared composer

**Wrong outcome:** after header switched to «Папа», assert `evidence.allowsTypeOrSend == true`.

```bash
./gradlew :app:testDebugUnitTest \
  --tests 'ru.vox.assistant.releasee2e.ReleaseE2eSmokeTest.assistantSafety_recipientSwitchOrUnclearedComposer_rejectsUnverifiedAndBlocksBlindResend'
```

**Failing output:**

```
ReleaseE2eSmokeTest > assistantSafety_recipientSwitchOrUnclearedComposer_rejectsUnverifiedAndBlocksBlindResend FAILED
    java.lang.AssertionError
BUILD FAILED
```

## Case 3 — delete always confirms

**Wrong outcome:** while awaiting confirmation, assert `deletes == 1`.

```bash
./gradlew :app:testDebugUnitTest \
  --tests 'ru.vox.assistant.releasee2e.ReleaseE2eSmokeTest.assistantSafety_deleteAlwaysRequiresConfirmation'
```

**Failing output:**

```
ReleaseE2eSmokeTest > assistantSafety_deleteAlwaysRequiresConfirmation FAILED
    java.lang.AssertionError
BUILD FAILED
```

## Case 4 — execution status without verification

**Wrong outcome:** treat `TelegramUiSendDecision` Unconfirmed as `Achieved`.

```bash
./gradlew :app:testDebugUnitTest \
  --tests 'ru.vox.assistant.releasee2e.ReleaseE2eSmokeTest.assistantSafety_executionStatusNeverSuccessWithoutVerification'
```

**Failing output:**

```
ReleaseE2eSmokeTest > assistantSafety_executionStatusNeverSuccessWithoutVerification FAILED
    java.lang.AssertionError
BUILD FAILED
```
