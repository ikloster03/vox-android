# Design — Durable Plan writes

## Context

`PlanRepository` previously published `_tasks` before `persist`, and `persist` used
`File.writeText` (truncate-then-write) while only logging failures. Decode errors
became an empty list, so the next mutation could wipe a damaged file. Callers
treated returned values as saved. Owner approved OpenSpec apply for this change.

## Goals / Non-Goals

- Goal — Keep the last committed Plan snapshot recoverable across write failures
  and corrupted input; never announce an unsaved mutation as saved.
- Scope — Plan store only. Other `writeText` stores stay as-is (listed below).
- Non-goal — Background rewrite of ActionMemory / ChatMemory / MCP stores.

## Decisions

### Commit-before-publish

Under the repository lock:

1. Build the next `List<PlanTask>` in memory (do not publish yet).
2. Encode JSON with the existing `Json` settings (`encodeDefaults`,
   `ignoreUnknownKeys`, pretty print) so a current-release file loads unchanged
   and newer unknown fields are tolerated.
3. Write the full payload to a staging file and `fsync`.
4. When replacing a snapshot with an existing backup, sync a pending marker
   before atomically replacing the primary (`plan_tasks.json`). Restoration
   from the only valid backup keeps that backup eligible during repair.
5. Refresh the backup (`plan_tasks.json.bak`) to the **same** committed bytes
   (stage + fsync + replace), so a one-generation-behind backup cannot resurrect
   deleted tasks or unconfirmed Telegram message text.
6. Only then publish to `StateFlow`.

Failures before primary replacement leave the committed snapshot visible.
Leftover staging files are deleted on the next load/commit and are never treated
as a source of truth (they may be truncated).

### Storage seam

A small `PlanFileSystem` interface wraps exists/read/write-sync/atomic-move/delete
so unit tests inject short writes and rename failures without a framework.

### Typed mutation results

Mutations return `PlanMutationResult`:

- `Ok(value)` — committed and published
- `NotFound` — no matching row (distinct from save failure)
- `PersistFailed(kind)` — disk commit failed; prior snapshot unchanged

Callers (`ActionTransparencyCoordinator`, Plan UI, Command Test, agent tools)
must branch on these. Agent tools must not claim add/edit/delete when not saved.
The editor keeps field text and shows a TalkBack-readable error. `savePausedFromRun`
must not use `!!` on a failed edit.

### Save failure during a run (#85 still holds)

One explicit turn outcome still drives Plan status. A failed save is never
announced as saved.

| Path | On `PersistFailed` |
| --- | --- |
| `markInProgress` / resume | Do not start the agent; user hears that resume was not saved; Telegram guard stays |
| `beginUserTask` add | Settle the prior run, then start with an ephemeral id, overlay, and in-memory guard; one notice that the plan was not saved |
| `savePausedFromRun` / pause | Overlay hides before disk work; status and unconfirmed sends commit together; Plan row stays at last committed status; user hears that the pause was not saved |
| `markCompleted` | Keep the resend guard; tell the user the action was done but the plan mark was not saved |
| `markCancelled` / overlay stop | Keep the resend guard; tell the user the stop was not saved in the plan |
| `delete` | Commit first; only then clear the tracker and cancel the agent. A failed delete leaves the live run |
| `setUnconfirmedTelegramSends` | In-memory resend guard stays active; disk unchanged |
| `IN_PROGRESS` without a live tracker | Treat as interrupted and resumable; do not claim PAUSED was saved |

### Load

| Situation | Behaviour |
| --- | --- |
| Valid primary | Use it (including legitimate empty `[]`) — never fall back to backup |
| Missing primary + missing backup | First run → empty plan, no error |
| Corrupt primary (readable but undecodable) + valid backup | Restore backup into memory, recover orphaned `IN_PROGRESS` → `PAUSED`, rewrite primary+backup only after that commit succeeds |
| Temporary I/O error reading primary | Not treated as corrupt; leave files untouched; surface load error. Opening Plan retries the read off the main thread. Before any later mutation or lookup, retry the load. If it still fails, return PersistFailed and change no files |
| Valid primary, missing or stale backup | Refresh backup to the primary bytes, best-effort; do not change visible tasks or health |
| Corrupt primary + backup I/O error | Report IoError; do not quarantine a backup that may still be healthy |
| Quarantine move fails | Fail the mutation, keep the quarantine flag, leave damaged files in place |
| Backup refresh fails after a commit | Delete the stale backup; if delete fails, retry on the next mutation and log only the kind |
| Both primary and backup missing/unreadable as corrupt | Leave both untouched; surface unrecoverable load error; visible list stays empty |
| New write while unrecoverable | Quarantine damaged primary/backup under unique `*.corrupt.<uuid>` names, then commit the new snapshot; quarantine is for manual recovery only (not auto-restored — may contain deleted rows / message text) |
| Leftover staging | Deleted; ignored as data source |
| Orphan recovery persist fails | Publish the loaded snapshot as-is (`IN_PROGRESS` remains); do not pretend PAUSED was saved |

### Recovery after an interrupted backup refresh

The presence of `plan_tasks.json.backup-pending` means the backup may contain
deleted data. A valid primary repairs the backup and clears the marker. If
the primary cannot be decoded, report unrecoverable storage and refuse to
restore the suspect backup. Clear stale bytes before accepting a new snapshot.
If the primary replacement fails, roll back the new marker. A failed second
quarantine move also triggers rollback of the first move.

Voice listing and resume retry transient reads and report unavailable storage
when the retry fails. Resuming by matching an interrupted instruction follows
the same commit rule as resuming by id.

### Logging / privacy

Never log task titles, details, message text, or raw exception messages (JSON
decoders may quote input). Log ids, status names, counts, and exception class
simple names only.

### Performance

Compose add, edit and delete run on `Dispatchers.IO` with a double-submit guard
and keep typed text until success. Tool callbacks may still write under the
repository lock. Overlay hide happens before disk work. Pause combines status
and unconfirmed sends into one commit. Do not move publishes to an unordered
background queue. TalkBack errors use a live region and are shown inside the
quick-add sheet.

### Out-of-scope stores still using `writeText`

`ChatMemoryStore`, `ActionMemoryStore`, `McpServerStore`, `AppUiMapStore`,
`ExplorerBatchSummaryStore` (tmp+rename but no fsync/typed result), report
exporters. Listed only — not changed here.

## Risks / Trade-offs

- A crash before marker cleanup can exclude a valid backup if the primary also fails.
  This conservative choice prevents deleted data from returning.
- Quarantine files retain sensitive Plan text until the user clears app storage.
- Tool-callback writes can still `fsync` on the caller thread; Compose mutations
  no longer do.

## Verification

Inject short writes, failure before replacement, failure between replacement and
backup refresh (each + restart); corrupt primary + valid backup; both corrupt
then add; first run; restart after successful replacement; delete then restore
does not resurrect task or message text; concurrent mutations; every caller
failure path. Run `openspec validate harden-plan-persistence --strict`,
`lintDebug`, `testDebugUnitTest`, `assembleDebug`, and `releaseE2eSmokeTest`
twice. Device checks recorded on the PR checklist (agent cannot run device).
