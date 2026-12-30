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
4. Atomically replace the primary (`plan_tasks.json`) with the staging file.
5. Refresh the backup (`plan_tasks.json.bak`) to the **same** committed bytes
   (stage + fsync + replace), so a one-generation-behind backup cannot resurrect
   deleted tasks or unconfirmed Telegram message text.
6. Only then publish to `StateFlow`.

Any failure leaves the previous primary, backup, and visible list intact.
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
| `markInProgress` / resume | Do not start or claim resume; return honest error |
| `beginUserTask` add | Do not start the tracker |
| `savePausedFromRun` / pause | Overlay still hides immediately; Plan row stays at last committed status; no crash; voice turn can finish |
| `markCompleted` / `markCancelled` / `delete` | Do **not** clear `TelegramResumeSendGuard` or `unconfirmedTelegramSends` |
| `setUnconfirmedTelegramSends` | In-memory resend guard stays active; disk unchanged |

### Load

| Situation | Behaviour |
| --- | --- |
| Valid primary | Use it (including legitimate empty `[]`) — never fall back to backup |
| Missing primary + missing backup | First run → empty plan, no error |
| Corrupt primary (readable but undecodable) + valid backup | Restore backup into memory, recover orphaned `IN_PROGRESS` → `PAUSED`, rewrite primary+backup only after that commit succeeds |
| Temporary I/O error reading primary | Not treated as corrupt; leave files untouched; surface load error; do not overwrite with empty or silently swap backup |
| Both primary and backup missing/unreadable as corrupt | Leave both untouched; surface unrecoverable load error; visible list stays empty |
| New write while unrecoverable | Quarantine damaged primary/backup under unique `*.corrupt.<epochMs>` names, then commit the new snapshot; quarantine is for manual recovery only (not auto-restored — may contain deleted rows / message text) |
| Leftover staging | Deleted; ignored as data source |
| Orphan recovery persist fails | Publish the loaded snapshot as-is (`IN_PROGRESS` remains); do not pretend PAUSED was saved |

### Backup resurrection window (honest)

After primary replace and before backup refresh completes, a crash leaves
primary=new and backup=old. Normal load prefers valid primary, so deletions
stick. The residual risk: primary is later corrupted **before** any successful
commit refreshes the backup — then restore would bring back the older snapshot
(including removed tasks / unconfirmed text). Same-content backup refresh
minimizes that window to “primary bit-rot between commit and backup sync”.
Quarantined files are never auto-applied for the same reason.

### Logging / privacy

Never log task titles, details, message text, or raw exception messages (JSON
decoders may quote input). Log ids, status names, counts, and exception class
simple names only.

### Performance

Plan mutations can run on the main thread (Compose save, quick-add, tool
callbacks). Writes stay synchronous under the lock so ordering and
commit-before-publish hold. Payloads are small; one `fsync` of the staging file
per commit is acceptable. Do not move publishes to an unordered background queue.

### Out-of-scope stores still using `writeText`

`ChatMemoryStore`, `ActionMemoryStore`, `McpServerStore`, `AppUiMapStore`,
`ExplorerBatchSummaryStore` (tmp+rename but no fsync/typed result), report
exporters. Listed only — not changed here.

## Risks / Trade-offs

- Same-content backup does not protect against primary corruption in the narrow
  window before backup refresh (documented above).
- Quarantine files retain sensitive Plan text until the user clears app storage.
- Synchronous `fsync` on main thread could hitch on a pathological flash device;
  Plan JSON size keeps this rare.

## Verification

Inject short writes, failure before replacement, failure between replacement and
backup refresh (each + restart); corrupt primary + valid backup; both corrupt
then add; first run; restart after successful replacement; delete then restore
does not resurrect task or message text; concurrent mutations; every caller
failure path. Run `openspec validate harden-plan-persistence --strict`,
`lintDebug`, `testDebugUnitTest`, `assembleDebug`, and `releaseE2eSmokeTest`
twice. Device checks recorded on the PR checklist (agent cannot run device).
