# Design — Explicit turn outcomes

## Context

AgentOrchestrator formats a confirmed tool error as assistant text while VoiceCallHandoffSessionPolicy may still infer success from a null error. Related implementation steps 01.

Checking only the last tool log, or overwriting a per-batch flag, dropped earlier failures. Exhausted turns left the Plan tracker idle, so a later continuation could not mark the same Plan row completed. Clarifying questions were treated as Completed, and NeedsInput always opened the yes/no confirmation prompt.

## Goals / Non-Goals

- Goal — Use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.
- Scope — preserve unrelated Vox behavior and existing user data. Keep #83 confirmation consent and #84 Telegram recipient verification intact.

## Decisions

- Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary.
- Track unresolved failures for the whole run in `TurnFailureLedger`, from typed `ToolResult` where possible. Keys are action identities (tool + normalized target: recipient, alarm time, UI selector/label from the live screen snapshot, package, city, phone, …), not bare tool names — so two recipients are two entries, and a retry may rephrase arguments. Ephemeral `node` ids resolve to stable label / resource id / role from the snapshot in use for the call. Tools without a known target use a normalized args fingerprint, never the bare name; a schema regression test fails when a new state-changing tool has no identity rule. Passive tools and ordinary Ok from `open_app` / `set_volume` / … clear only their own key — never another action's failure or all UI misses. `looksLikeGoalEvidence` is allowlist-only (no `else -> !incomplete`). Screen handoffs clear only on structured `ToolResult.GoalAchieved` for the same identity (Telegram recipient gate + guarded Send + post-click confirm), built with the JSON API and the same chat normalization (including chat/text swap). Intermediate `ui_action` misses are tagged to the open handoff/unconfirmed goal and settle only when that goal is verified; success of a second goal does not clear misses from the first. Unknown-tool and Denied outputs stay unresolved. The ledger survives step-budget continuation.
- `TelegramResumeSendGuard` holds several pending entries keyed by Plan task id + chat + text (in memory and on that Plan row as `unconfirmedTelegramSends` with `beforeMessageCount` + `sendStartedAtEpochMs`; complete/cancel/delete clear only that row's entries; message text never logged). An unconfirmed guarded UI Send records a pending entry via `TelegramUiSendDecision` (production path used by tests). A second adapter call or guarded UI Send is blocked until the **target** chat is open per the #84 recipient check **and the text is absent** (unlock), the outgoing message is tied to this send via count growth or `correlateSendTimestamp` (resolve as done), the user is asked when ambiguous or the text is visible but untied (**only while resuming that send**), or the user explicitly asks to send again. Unrelated Telegram `read_screen` during other work returns the normal screen.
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

Voice and UI resume restore the same Plan-scoped guard before dispatch. Screen checks and explicit retry replies apply only to the active row. A remaining unconfirmed send vetoes completion and recipe persistence. Tap aliases share an identity when their target matches.

## Verification

Cover confirmed success, rejection, follow-up, tool failure, exhausted budget, local answers, lost-failure recovery, continuation re-arm and clarification in the session policy and release smoke suite. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
