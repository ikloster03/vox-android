## ADDED Requirements

### Requirement: Batch Default-Apps Exploration Queue
The system SHALL offer «Исследовать все приложения по умолчанию» on App Explorer Settings. Before start, it SHALL confirm with the queued app list, count, and ETA from the per-app explorer time budget. The queue SHALL use unique packages from the default-apps store in category order, skipping Vox Tasks/Notes, unassigned, uninstalled, and non-launchable packages with a logged reason.

#### Scenario: Confirmation shows queue and ETA
- **WHEN** the user taps «Исследовать все приложения по умолчанию» and at least one eligible default app is queued
- **THEN** a confirmation dialog lists those apps, shows the count, and shows an estimated duration before the batch starts

#### Scenario: Dedupe keeps first category order
- **WHEN** messenger and maps both point at the same installed package
- **THEN** that package appears once in the queue at the earlier category’s position

#### Scenario: Vox Tasks/Notes are skipped
- **WHEN** Tasks or Notes resolve to the Vox package
- **THEN** those categories are omitted from the queue and the skip is logged

#### Scenario: Uninstalled package is skipped
- **WHEN** a category has a stored package that is not installed
- **THEN** it is omitted from the queue with a logged uninstalled reason

### Requirement: Sequential Read-Only Batch Runner
`AppExplorerBatchSession` SHALL explore queued apps one after another via the existing `AppExplorerEngine` budgets and read-only guard. Between apps it SHALL return to Home or Vox and wait for the next target foreground. Per-app failure, crash, timeout, or stall SHALL record FAILED or TIMEOUT and continue. Per-app maps and recipes SHALL persist as in single-app mode. The microphone SHALL stay off.

#### Scenario: Failure continues to next app
- **WHEN** exploration of app N fails or times out
- **THEN** that entry is marked FAILED or TIMEOUT and exploration of app N+1 still starts

#### Scenario: Between-app reset
- **WHEN** exploration of one queued app finishes (any status)
- **THEN** the runner returns to Home or Vox and waits for the next target package foreground before exploring it

#### Scenario: Read-only guard unchanged
- **WHEN** a batch explores a messenger app
- **THEN** `ExplorerActionGuard` still refuses editable, checkable, password, and mutating controls

### Requirement: Batch Progress TTS And Cancel
A running batch SHALL show live progress with Stop and speak short index/label TTS for TalkBack without reading nodes. Cancel via explorer Stop, user intervention, or the `action-transparency` overlay Stop (`VoxActionStop` → `onStopRequested`) SHALL end the batch as CANCELLED with a saved partial summary. A11y death or process kill SHALL end as INTERRUPTED without auto-resume.

#### Scenario: Progress announcement
- **WHEN** the batch starts exploring the third of twelve queued apps labeled «Яндекс Карты»
- **THEN** TTS speaks a short «Исследую 3 из 12: Яндекс Карты» (or EN equivalent) without dumping nodes

#### Scenario: User cancel stops queue
- **WHEN** the user presses Stop during batch exploration of app 2 of 8
- **THEN** no further apps are explored, the overlay is hidden, and the batch status is CANCELLED with a partial summary

#### Scenario: Overlay Stop cancels batch via action-transparency
- **WHEN** a default-apps batch is running and `ActionAutomationHooks.onStopRequested` fires from `VoxActionStop`
- **THEN** the batch queue stops immediately as CANCELLED with a partial summary and does not start the next app

#### Scenario: Accessibility death interrupts without resume
- **WHEN** `VoxAccessibilityService` unbinds mid-batch
- **THEN** the batch ends as INTERRUPTED, partial summary is saved, and no automatic restart occurs after the service reconnects

#### Scenario: Process kill recovers as interrupted
- **WHEN** the Vox process dies mid-batch and starts again
- **THEN** the saved partial summary is shown as INTERRUPTED and the batch does not resume

### Requirement: Combined Batch Summary And Share
After a batch completes, cancels, or is interrupted, the system SHALL produce one combined summary with an entry per attempted app (status, steps, duration, screens, recipes found) and SHALL share it as an anonymized file via `SelfCheckRedactor`-style redaction with no personal data.

#### Scenario: Share redacts personal data
- **WHEN** the user shares a batch summary that somehow contained an email or phone-like string in a note field
- **THEN** the exported file has those values redacted while package names and status codes remain readable

#### Scenario: Partial summary after cancel
- **WHEN** the user cancels after two of five apps finished
- **THEN** the summary includes entries for the completed apps and marks the batch CANCELLED
