# Tasks — Explicit turn outcomes

## 1. Contract

- [x] 1.1 Capture the case where a confirmed tool returns an error or its goal cannot be verified. Verify that the run remains recoverable, no completion is announced and no successful recipe is saved.
- [x] 1.2 Cover the case where the user rejects a pending action. Verify that the turn reports cancellation and neither executes the tool nor marks its Plan entry completed.

## 2. Implementation

- [x] 2.1 Map confirmed, rejected, stalled and exhausted turns at the orchestration boundary.
- [x] 2.2 Feed the outcome through AgentSessionController and ActionTransparencyCoordinator after goal verification.
- [x] 2.3 Keep unresolved tool failures across the whole turn and step-budget continuation; passive or unrelated later tools must not clear them.
- [x] 2.4 Re-arm the same Plan entry on continuation / confirmation / clarification resume so a later Completed can finish the original task.
- [x] 2.5 Treat clarifying questions and ambiguous Telegram recipients as NeedsInput without the yes/no confirmation prompt.
- [x] 2.6 Key failures by action identity (tool + normalized target); a success for another target must not clear them.
- [x] 2.7 Passive tools clear their own later success; soft observations may clear when a primary goal is verified; weather without success stays Failed.
- [x] 2.8 Screen handoffs clear only on structured `GoalAchieved` (Telegram gate + guarded Send + confirm); no second adapter send required.
- [x] 2.9 Resolve `ui_action` node ids to stable snapshot identity; settle intermediate misses on goal verify, not on unrelated taps.
- [x] 2.10 Explicit identity rules for state-changing tools (incl. System API / Vox Tasks/Notes / AppFunctions) + schema regression test; args fingerprint fallback.
- [x] 2.11 Enforce `TelegramResumeSendGuard` on resume (Plan + «продолжи»); cover confirmed alarm-off through `AlarmGoalTurnGate` end to end in unit tests.
- [x] 2.12 `looksLikeGoalEvidence` allowlist-only; scoped UI-miss clearing per goal; no erase via read_screen/open_app/set_volume/time.
- [x] 2.13 Unconfirmed guarded UI Send records pending; guard covers second UI Send; production `TelegramUiSendDecision` used by tests.
- [x] 2.14 Chat-checked only with #84 target chat; already-sent resolves done; ambiguous asks; multi-pending + Plan persistence without logging message text.
- [x] 2.15 `telegramIdentityArgsJson` via JSON API + shared chat normalization (quotes / swap).
- [x] 2.16 AlreadySent only via beforeCount growth or `correlateSendTimestamp`; visible-but-untied asks on resume; unlock only when target chat open and text absent.
- [x] 2.17 Pending sends keyed by Plan entry id; complete/delete/restore scoped so Мама/Папа do not clear each other (incl. after restart).
- [x] 2.18 AskUser only when `resumeGuardAllowAsk` (restored resume of that send); unrelated Telegram reads return the normal screen.
- [x] 2.19 Resume test asserts UNIQUE `TargetChatOpen` without explicit-resend fallback; explicit request tested separately.
- [x] 2.20 Exercise voice resume after repository reload, isolate retry permission by Plan id, and reject completion while a send is still unverified.
- [x] 2.21 Reuse verified Telegram delivery within the turn if ReAct queued the same send after the screen check.

## 3. Acceptance

- [x] 3.1 Cover confirmed success, rejection, follow-up, tool failure, exhausted budget and local answers in the session policy and release smoke suite.
- [x] 3.2a Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice.
- [ ] 3.2b Record device checks for affected surfaces (Xiaomi 17 / HyperOS / TalkBack) — cannot be done in this cloud environment.
