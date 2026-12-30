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
  recipient gates (#84). Telegram / missing-slot clarifications reuse the same
  live-session pending context so the follow-up reply is not orphaned.

## Decisions

### Separate read-only fuzzy search from mutation resolution

- `PlanRepository.lookup(query, excludeFuzzyIds)` is the only fuzzy entry point.
  It returns a typed `PlanLookupResult`: `Unique`, `Ambiguous(candidates)`,
  `NotFound`, or `StoreUnreadable` (preserves #86 IoError behaviour).
- Mutations (`edit` / `delete` / `mark*`) accept an **exact id only**. No title
  fallback under the write lock.

### Resolution order

1. Exact id → `Unique` (the current run’s own row may still be addressed by id).
2. Exact title (ignoreCase), collecting **all** matches after excluding the
   current run id from title/details matching:
   - one → `Unique`; more than one → `Ambiguous` (stop; do not fall through).
3. Otherwise partial matches on title **or** details (ignoreCase), same
   exclusion:
   - one → `Unique`; more than one → `Ambiguous`; none → `NotFound`.

At each matching level, **unfinished** tasks (`PLANNED` / `IN_PROGRESS` /
`PAUSED`) win. Finished rows (`COMPLETED` / `CANCELLED`) are used only when no
unfinished task matches that level. That stops an old command row such as
«удали молоко» from shadowing an open «Купить молоко».

The live voice command is persisted as an `IN_PROGRESS` Plan row by
`beginUserTask` **before** tools run. Title/details matching for edit, delete,
and labeled resume MUST exclude that current run id. Otherwise «удали молоко»
is always ambiguous next to «Купить молоко», and with no real match the command
row itself becomes the unique target.

**Single partial match:** may be edited, deleted, or resumed. The delete
confirmation prompt always names that task’s **full title** (plus a short
spoken distinguisher when helpful), never the raw query fragment alone.

### Live session pending choice

`AgentSessionController.runTurn` reseeds history from stored user/assistant
text only. Tool messages and unanswered user turns are not available on the
next turn. Therefore an ambiguous Plan lookup (and other clarifications,
including Telegram recipient/text) MUST keep a live `PendingClarification` on
the cached `AgentOrchestrator`:

- original user request
- spoken question
- pending tool name and **original arguments** (an edit’s new title/details
  survive the choice turn)
- ordered candidate ids (never spoken, never written to chat history or UI)

A clear ordinal or number («2», «вторую») is resolved **in code** against that
ordered list. A free-text reply is matched against offered titles, details, and
spoken status labels **before** treating it as a new request: one unique match
selects that task; several matches ask again. Only then may Plan-choice
replies that look like new commands («позвони…», «открой…») start a different
action. Telegram clarifications have no Plan choices, so free-text answers
(including those words) stay answers.

Cancel for clarifications is **whole-phrase refusal only** («нет», «отмена»,
«стоп»). Substring cancel from the #83 yes/no matcher MUST NOT apply here, so
«у меня нет времени» as message text does not abort.

The main system prompt is installed **first**. Clarification context is a
**separate** system message (prefixed) that `ensureSystemPrompt` /
`refreshSystemPrompt` must not overwrite, so ids and original tool arguments
survive every ReAct step.

Choosing a delete target still asks for the yes. A chosen **edit** derives
success/failure from the typed tool result and the failure ledger (not from
stripping `error:` strings): not-found, unsaved write, and unreadable store
after a choice are Failed — nothing marked COMPLETED, no recipe, honest
speech. A chosen **resume** only arms the task and **continues** the ReAct
loop with that task’s instructions (same as an unambiguous resume); COMPLETED
applies only after the loop finishes successfully, and a failed loop leaves
the task PAUSED.

Pending state is cleared on use, cancel, session close, or an unrelated new
request. An unrelated reply MUST NOT select a candidate.

### Distinguishable options (ambiguous)

Speak at most **five** numbered options. If more match, say how many remain
and ask the user to narrow the request. Each option includes index, status,
a short details snippet, and created time. Include the **date** when the same
clock time would otherwise make options from different days sound identical.
Raw ids are not read aloud.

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

UI delete dialogs (Plan root, Completed, and the task editor) capture the task
when the dialog opens so a later live-row change cannot silently rewrite the
consent snapshot.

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

### Tool batches

If a tool in a batch returns clarification or failure, later calls in the same
batch are not executed and are recorded as skipped so the LLM tool-call
sequence stays valid. They are not treated as done.

### Outcomes (#85)

Ambiguous, stale, and not-found results are `ToolResult.Err` or
`NeedsClarification` / NeedsInput — never `Ok`. They must not mark the Plan
COMPLETED, must not record ActionMemory success, and must not learn a recipe.

### Logging

Plan lookup, Plan clarification, `list_plan_tasks`, `toolSummary`, diagnostics,
and the self-check report record only result kind and candidate count — never
task titles, details, the user query, or candidate ids.

### Locale

Spoken Plan options, delete summaries, status labels, and stale/not-found
messages follow `AgentLocale` (RU/EN).

## Risks / Trade-offs

- Narrow spoken options may need a second turn; prefer clarity over guessing.
- Keeping ids only in the live orchestrator avoids leaking them into chat while
  still letting a numbered reply resolve without the model seeing history tools.

## Out of scope (similar first-match risk)

- Built-in Vox Tasks (`VoxTasksAgentBridge.resolveTask`) and Notes
  (`VoxNotesAgentBridge.resolveNote`) still resolve by id then first title
  match. Same class of bug if duplicates exist; not changed here.

## Verification

Unit tests drive `AgentSessionController` with real `beginUserTask` and
`seedHistory`. The fake LLM may use only ids present in the request it
receives. Cover choose-by-number/word/title/description; edit success and
typed failures after a choice; resume that continues ReAct (COMPLETED only
after work, PAUSED on failure); clarification cancel vs embedded «нет»;
title match before unrelated; Telegram free-text answers; main prompt first
with surviving clarification context; command-row exclusion; >5 matches;
same title/time on different days; `list_plan_tasks` kind/count-only logs.

Gates: `openspec validate disambiguate-plan-mutations --strict`, `lintDebug`,
`testDebugUnitTest`, `assembleDebug`, `releaseE2eSmokeTest` ×2. Device checks on
Xiaomi 17 / HyperOS remain manual (checklist on the PR).
