# Tasks — Durable Plan writes

## 1. Contract

- [x] 1.1 Capture the case where a write fails before replacement and the process restarts. Verify that the previous snapshot and visible task IDs remain intact and the mutation is reported as failed.
- [x] 1.2 Cover the case where the primary JSON is corrupt and its backup is valid. Verify that startup restores the last valid snapshot and recovers orphaned active tasks as paused.

## 2. Implementation

- [x] 2.1 Stage each mutation under the repository lock, atomically replace the JSON file with backup recovery and publish only after commit.
- [x] 2.2 Keep existing IDs and serialized fields.
- [x] 2.3 Prevent stale backup restoration across restart, roll back partial quarantine and cover failed implicit resume and voice read retries.

## 3. Acceptance

- [x] 3.1 Inject short writes, malformed primary and backup, missing first-run file and restart after successful replacement. Also cover IoError mutations, quarantine move failure, corrupt primary with backup I/O, stale backup after a failed refresh, startup backup sync, resume guard merge, and unsaved-run single-row saves.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.

### 3.2 split — automated (agent)

- [x] 3.2a `lintDebug`, `testDebugUnitTest`, `assembleDebug`
- [x] 3.2b `releaseE2eSmokeTest` ×2
- [ ] 3.2c CI green on final head

### 3.2 split — device (owner / Xiaomi 17 / HyperOS 3.0.303.0 / TalkBack)

- [ ] Overlay still hides immediately on pause when a Plan save fails
- [ ] Plan editor keeps typed text and announces save/delete errors via TalkBack
- [ ] Quick-add failure leaves draft visible with an error
- [ ] After force-stop mid-write, restart restores last committed tasks (no empty wipe)
- [ ] Delete confirmation still required; deleted task + unconfirmed Telegram text do not return after restart
- [ ] Self-check Plan section still shows counts only (no titles / message text)
