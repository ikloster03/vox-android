## ADDED Requirements

### Requirement: Alarm Tab Recovery Before Unsupported
Opening the alarm list SHALL exit Clock selection mode and dismiss obvious dialogs,
wait for tab layout, and retry with a bounded number of Back + relaunch attempts
before reporting `no_alarm_tab`. When the alarm page is already showing (alarm
toggles / alarm content with no other clock tab selected), the routine MUST treat
that as success even if the alarm tab node lacks a selected state.

#### Scenario: Already on alarm page
- **WHEN** Clock shows alarm times and no other tab is selected
- **THEN** alarm navigation succeeds without requiring a selected «Будильник» node

#### Scenario: Selection mode at first open
- **WHEN** Clock opens in selection mode from leftover cleanup
- **THEN** selection is cancelled and the alarm tab is sought again before
  `no_alarm_tab`

### Requirement: Positive Stopwatch Idle
Stopwatch stop SHALL pass only on positive idle evidence: zero readout (when a
readout is visible), no ticking across two samples, and no resume/reset control.
Reset MUST be verified to have changed or cleared the prior readout.
`UNKNOWN` and `PAUSED` MUST never pass.

#### Scenario: Zero idle stopwatch
- **WHEN** stopwatch shows 00:00, is not ticking, and has no resume/reset
- **THEN** stop reports idle success

#### Scenario: Unknown never passes
- **WHEN** stopwatch state is `UNKNOWN` after reset attempts
- **THEN** stop fails with `clock_unknown` and leftover `stopwatch`

### Requirement: World City Cleanup Reason And Stale Sweep
World-city cleanup SHALL write the machine reason code that caused skip/fail into
the scenario report (`cleanup_detail` or equivalent). Batch-start leftover cleanup
SHALL remove cities recorded in the leftover store by earlier runs when deletes are
confirmed. A city the run did not record MUST NOT be deleted.

#### Scenario: Cleanup skip reason visible
- **WHEN** city cleanup is SKIPPED because the artifact could not be identified
- **THEN** the report line includes a machine reason such as `artifact_unidentified`

#### Scenario: Earlier-run city cleared at pack start
- **WHEN** the leftover store holds a city from a prior run and deletes are confirmed
- **THEN** pack-start cleanup removes that city before new scenarios run

### Requirement: Absent Recents Card Honesty
When Recents has no card for a tested package and the package is verifiably not in
the foreground and has no accessibility window, the closer SHALL report a distinct
truthful state (for example `closed_via=not_in_recents`) and MUST NOT claim
`closed_via=recents_dismiss`.

#### Scenario: Contacts absent from Recents and foreground
- **WHEN** Contacts has no Recents card, is not foreground, and has no window
- **THEN** close reports `not_in_recents` (or equivalent) rather than
  `recents_dismiss`

### Requirement: Package-Bound Media Start Reasons
Yandex Music start SHALL attempt a media-session / transport play strictly bound to
`ru.yandex.music` when in-app controls are insufficient, and SHALL distinguish
`media_not_started`, `media_login_required`, `media_paywall`, `media_onboarding`,
`media_no_network`, and `playback_undetected` instead of a single opaque failure
whenever those states are recognizable.

#### Scenario: Login wall
- **WHEN** Ya.Music shows a login screen and playback cannot start
- **THEN** status uses `media_login_required`, not a generic `media_not_playing`

### Requirement: VLC Playback Detection And Batch Ownership
VLC video start SHALL accept session/window pause evidence when on-screen controls
hide. A scenario MUST NOT leave playing media for the next scenario. Cleanup MUST
confirm playback stopped even when start was judged failed. `already_in_use` MUST
NOT be returned for playback that the same batch started.

#### Scenario: Batch-owned playback is not already_in_use
- **WHEN** a prior scenario in the batch started media for the package
- **THEN** the next media scenario does not skip with `already_in_use`

### Requirement: Notification Access Off Reason
When package media controls cannot be matched and notification listener access for
Vox is off, the scenario SHALL report `notification_access_off` (with a short
Russian UI hint) instead of a generic `package_notification_unmatched`. Unattributed
controls MUST still never be pressed.

#### Scenario: Listener disabled
- **WHEN** notification access is off and no package-matched shade/CC controls exist
- **THEN** outcome reason is `notification_access_off`

### Requirement: Privacy-Safe Scenario Diagnostics In Report
For non-passed scenarios the shared report SHALL include a compact `diag=` field with
privacy-safe machine tokens only (view ids, classes, control states, detected clock
state, tab count, reason codes). It MUST NOT include node text, contentDescription,
titles, city names, alarm labels, or contact names. The report header SHALL include
Vox `version` and `versionCode`.

#### Scenario: Failed clock step carries diag
- **WHEN** a clock scenario fails or is unsupported
- **THEN** the report line includes `diag=` without personal text

#### Scenario: Header versions
- **WHEN** a batch report is formatted
- **THEN** it includes `version=` and `versionCode=`
