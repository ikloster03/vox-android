# Design — Explicit turn outcomes

## Context

AgentOrchestrator formats a confirmed tool error as assistant text while VoiceCallHandoffSessionPolicy may still infer success from a null error. Related implementation steps 01.

Checking only the last tool log, or overwriting a per-batch flag, dropped earlier failures. Exhausted turns left the Plan tracker idle, so a later continuation could not mark the same Plan row completed. Clarifying questions were treated as Completed, and NeedsInput always opened the yes/no confirmation prompt.

## Goals / Non-Goals

- Goal — Use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.
- Scope — preserve unrelated Vox behavior and existing user data. Keep #83 confirmation consent and #84 Telegram recipient verification intact.

## Decisions

- Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary.
- Track unresolved failures for the whole run in `TurnFailureLedger`, from typed `ToolResult` where possible. Keys are action identities (tool + normalized target: recipient, alarm time, UI selector/label from the live screen snapshot, package, city, phone, …), not bare tool names — so two recipients are two entries, and a retry may rephrase arguments. Ephemeral `node` ids resolve to stable label / resource id / role from the snapshot in use for the call. Tools without a known target use a normalized args fingerprint, never the bare name; a schema regression test fails when a new state-changing tool has no identity rule. Passive tools clear only their own later success; they never clear another tool's failure. Soft observation failures (`read_screen`, `wait_for`, …) may also clear when a primary goal is verified. Screen handoffs («продолжи через ui_action») clear only on structured `ToolResult.GoalAchieved` for the same identity (app-layer evidence: Telegram recipient gate + guarded Send + post-click confirm), never on phrase matching of typed results or an arbitrary `ui_action` success. Intermediate `ui_action` misses settle when that goal evidence arrives; an unrelated successful tap does not clear them. Unknown-tool and Denied outputs stay unresolved. The ledger survives step-budget continuation. Resume after an unconfirmed send must not call the Telegram adapter again for the same chat+text until `read_screen` checked the chat or the user explicitly asked to send again (`TelegramResumeSendGuard`).
- Feed the outcome through AgentSessionController and ActionTransparencyCoordinator after goal verification.
- On continuation affirmation, confirmation reply, or clarification answer, re-arm the same `planTaskId` (IN_PROGRESS, no duplicate) so the final outcome can complete Plan and show the overlay as in a normal run. Decline leaves the task paused. An unrelated new request does not touch the old entry.
- Clarification uses `ToolResult.NeedsClarification` (ambiguous or missing Telegram recipient) or a downgrade-only missing-slot question check. It sets `awaitingClarification`, not `awaitingConfirmation`. Overlay auto-listen for clarification submits ordinary text, not the yes/no confirmation mode. The answer continues the same Plan entry. Chat replies that merely end with a polite question still Complete.
- A confirmed sensitive tool still consults `TurnFailureLedger`: an earlier unresolved failure keeps the turn Failed even if the confirmed tool succeeds.
- Microphone auto-listen after TTS is allowed while the assistant is open and the user is answering confirmation or clarification. Final replies still do not auto-listen.

## Risks / Trade-offs

A valid informational answer can have zero tools. Preserve local time answers and dialer handoff while requiring evidence for claimed device work.

The missing-slot clarification check is wording-based and may only downgrade success, never create it.

Cross-tool alternative routes that cannot be tied to the same action identity stay Failed rather than guessing success. A node-only UI miss followed by a differently labeled tap stays Failed when the targets cannot be matched.

Where reliable post-action verification does not yet exist (notes UI save, email Sent folder, some call_telegram screen paths), the handoff stays unresolved and the turn fails safe rather than inventing evidence.

## Verification

Cover confirmed success, rejection, follow-up, tool failure, exhausted budget, local answers, lost-failure recovery, continuation re-arm and clarification in the session policy and release smoke suite. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
