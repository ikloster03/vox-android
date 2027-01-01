# Tasks — Shared action authorization

## 1. Contract

- [x] 1.1 Capture the case where a project deletion follows explicit app selection. Verify that Vox still asks for deletion confirmation and rejects consent for a changed target.
- [x] 1.2 Cover the case where a normal message names a channel or has a configured default. Verify that Vox uses that channel without redundant confirmation while a missing default triggers clarification.

## 2. Implementation

- [x] 2.1 Centralize classification and pending consent in a domain policy returning allow, clarify, confirm or deny.
- [x] 2.2 Include canonical arguments and target identity in a single-use decision and invalidate it on edits or session changes.

## 3. Acceptance

- [x] 3.1 Exercise the routing matrix and concurrent double-confirmation for projects, notebooks, Plan and forget-fact actions.
- [ ] 3.2 Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
