# Tasks — Durable Plan writes

## 1. Contract

- [ ] 1.1 Capture the case where a write fails before replacement and the process restarts. Verify that the previous snapshot and visible task IDs remain intact and the mutation is reported as failed.
- [ ] 1.2 Cover the case where the primary JSON is corrupt and its backup is valid. Verify that startup restores the last valid snapshot and recovers orphaned active tasks as paused.

## 2. Implementation

- [ ] 2.1 Stage each mutation under the repository lock, atomically replace the JSON file with backup recovery and publish only after commit.
- [ ] 2.2 Keep existing IDs and serialized fields.

## 3. Acceptance

- [ ] 3.1 Inject short writes, malformed primary and backup, missing first-run file and restart after successful replacement.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
