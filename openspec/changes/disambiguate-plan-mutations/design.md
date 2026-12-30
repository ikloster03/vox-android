# Design — Stable Plan mutation targets

## Context

`PlanRepository.findIndexLocked` picked the first title or detail substring. A spoken
label could match multiple tasks or resolve differently by the time the user
agreed. Related implementation steps 01 (voice consent) and 04 (durable Plan
writes). Owner approved OpenSpec apply for this change.

## Goals / Non-Goals

- Goal — Bind Plan edits, deletion, and labeled resume to a uniquely selected
  task; confirm deletion against that identity; leave other tasks untouched on
  ambiguity or stale consent.
- Scope — Plan store, Plan voice tools, Plan UI delete dialog, confirmation
  rewrite for `delete_plan_task`. Built-in «Задачи» / «Заметки» stay out of scope
  (they still first-match by title — noted below, not changed).
- Non-goal — Changing unrelated confirmation vocabulary (#83) or Telegram
  recipient gates (#84).

## Decisions

### Separate read-only fuzzy search from mutation resolution

- `PlanRepository.lookup(query)` is the only fuzzy entry point. It returns a
  typed `PlanLookupResult`: `Unique`, `Ambiguous(candidates)`, `NotFound`, or
  `StoreUnreadable` (preserves #86 IoError behaviour).
- Mutations (`edit` / `delete` / `mark*`) accept an **exact id only**. No title
  fallback under the write lock.

### Resolution order

1. Exact id → `Unique`.
2. Exact title (ignoreCase), collecting **all** matches:
   - one → `Unique`; more than one → `Ambiguous` (stop; do not fall through).
3. Otherwise partial matches on title **or** details (ignoreCase):
   - one → `Unique`; more than one → `Ambiguous`; none → `NotFound`.

**Single partial match:** may be edited, deleted, or resumed. The delete
confirmation prompt always names that task’s **full title** (plus a short
spoken distinguisher when helpful), never the raw query fragment alone.

### Distinguishable options (ambiguous)

Offer a few short spoken options that stay distinct even when titles match:
index number, status label, a short details snippet, and a compact created-time
hint. Raw ids are **not** read aloud. The tool history carries an agent-only
hint with ids so the follow-up tool call can pass the chosen id exactly.

### Resolve before confirmation; bind consent to one call

For `delete_plan_task` (SENSITIVE):

1. `SensitiveCallPreparer` resolves via `lookup` **before**
   `ConfirmationGuard.beforeExecute`.
2. Ambiguous / not-found / unreadable → clarification or failure; **no** pending
   confirmation is published.
3. Unique → rewrite pending arguments to
   `{id, confirmed_title, confirmed_details}` and a summary that names the
   resolved full title. `ConfirmationGuard` stores that `PendingAction` instance
   only (#83 identity + consume-once). A different or later call cannot reuse it.

Edits and labeled resume are SAFE: they resolve the same way and ask for
clarification when ambiguous; they do **not** add a new yes/no confirmation when
the target is unique. Resume without a label (latest paused) is unchanged.

### Material change at execution (stale consent)

Under the repository lock, before committing a consented delete (voice or UI):

- Id missing → change nothing; tell the user to select again (`NotFound`).
- Id present but `title` or `details` differ from the consent snapshot → change
  nothing; tell the user to select again (`Stale`).
- **Not** material: `status`, `updatedAt`, `createdAt`, `lastCompletedStep`,
  `scheduledNote`, `unconfirmedTelegramSends`. A running task may pause or update
  its step without forcing endless re-asking.

Never fall back to a title match after consent.

### Active / paused run on delete

Only when the deleted id matches the live tracker run: clear tracker (no PAUSED
persist), cancel the agent, hide overlay, and clear **that** task’s Telegram
guard — and only after a successful commit. A failed save leaves run and guard
unchanged. Deleting a **different** task must not stop the active run or hide
its overlay.

### Outcomes (#85)

Ambiguous, stale, and not-found results are `ToolResult.Err` or
`NeedsClarification` / NeedsInput — never `Ok`. They must not mark the Plan
COMPLETED, must not record ActionMemory success, and must not learn a recipe.

### Logging

Logs, diagnostics, and self-check report only ids, counts, and result kinds —
never task titles, details, or other user text.

## Risks / Trade-offs

- Narrow spoken options may need a second turn; prefer clarity over guessing.
- Extending `NeedsClarification` with an optional `agentHint` keeps ids out of
  TTS while giving the model enough to call the chosen id.

## Out of scope (similar first-match risk)

- Built-in Vox Tasks (`VoxTasksAgentBridge.resolveTask`) and Notes
  (`VoxNotesAgentBridge.resolveNote`) still resolve by id then first title
  match. Same class of bug if duplicates exist; not changed here.

## Verification

Unit tests: duplicate «купить», identical titles, details-only match, exact id,
exact title that is a substring of another, confirmed task replaced by a new
title twin, rename between prompt and yes, status-only change between prompt and
yes, refusal, stale UI id, active/paused delete by voice and UI, delete of
another task while a run is active, failed save, choose-then-confirm end to end.

Gates: `openspec validate disambiguate-plan-mutations --strict`, `lintDebug`,
`testDebugUnitTest`, `assembleDebug`, `releaseE2eSmokeTest` ×2. Device checks on
Xiaomi 17 / HyperOS remain manual (checklist on the PR).
