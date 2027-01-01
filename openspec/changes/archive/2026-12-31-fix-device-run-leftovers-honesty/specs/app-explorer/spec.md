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

### Requirement: Clock Tab Tap Before Content Match
When the target Clock tab node is present and not known to be selected, open-tab
SHALL tap that tab. Content-only recognition SHALL be used solely when no tab
strip is visible, and only with evidence unique to that page. Shared
pause/cancel/zero-readout MUST NOT cross-classify Timer and Stopwatch. World
MUST NOT be taken for Alarm.

#### Scenario: Running stopwatch does not skip timer tab
- **WHEN** Stopwatch is running and the Timer tab is present but unselected
- **THEN** the timer scenario taps Timer before acting

#### Scenario: World is not Alarm
- **WHEN** the World page is showing
- **THEN** `clockPageShows(ALARM)` is false

### Requirement: Positive Stopwatch Idle
Stopwatch stop SHALL pass only on positive idle evidence: a visible zero time
readout, or a labelled idle start on a confirmed stopwatch page, with no
pause/reset/cancel and no tick across two samples. Blank screens MUST fail.
An empty before-reset readout MUST NOT count as reset effect. `UNKNOWN` and
`PAUSED` MUST never pass.

#### Scenario: Zero idle stopwatch
- **WHEN** stopwatch shows 00:00, is not ticking, and has no resume/reset
- **THEN** stop reports idle success

#### Scenario: Blank screen is not idle
- **WHEN** stopwatch page has no readout and no start control
- **THEN** `isPositiveStopwatchIdle` is false and stop fails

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
A missing Recents card MAY count as closed ONLY when the list was fully scanned
AND `isProcessRunning == false`. Otherwise close SHALL report
`not_in_recents_unverified`, `app_closed=no`, and keep the package in
`apps_left_open`. Never return `closed=true` from absence after HOME alone.

#### Scenario: Unverified missing card stays open
- **WHEN** Recents has no matching card but process state is unknown or running
- **THEN** close reports `not_in_recents_unverified`, `app_closed=no`, and the
  package remains in `apps_left_open`

#### Scenario: Verified absent after full scan
- **WHEN** Recents was fully scanned and the process is confirmed not running
- **THEN** close may report `not_in_recents` with `app_closed=yes`

#### Scenario: Verification interrupted after dismiss
- **WHEN** the overview disappears during the verification scan
- **THEN** the report shows `app_closed=no` and the package remains in `apps_left_open`

### Requirement: Recents Close Privacy-Safe Evidence
Close reports SHALL include privacy-safe evidence codes only: card count,
`scan_end=yes|no`, `process=yes|no|unknown` — never card titles. Contacts/Phone
alias matching SHALL include Phone / Телефон / Контакты labels for the package.

#### Scenario: Evidence codes without titles
- **WHEN** a missing-card close is reported
- **THEN** cleanup detail includes `cards=`, `scan_end=`, and `process=` without
  card titles

### Requirement: Yandex Music Play Before Blockers
Yandex Music start SHALL try in-app play/vibe first. Session play is allowed only
for a package-bound session when the notification listener is on; unbound media
keys MUST never be sent. Plus/premium banners or title substrings MUST NOT cause
`UNSUPPORTED` before a play attempt.

#### Scenario: Home with Plus banner still tries play
- **WHEN** Ya.Music home shows a Plus banner and playlist titles with those words
- **THEN** start still attempts play and does not return a paywall/login blocker
  before that attempt

### Requirement: Media Blocker Reasons After Failed Start
A playback blocker MAY be reported only after a failed start, and only for
whole-word / exact labels on an actionable control (not titles). Distinct reason
codes remain: `media_not_started`, `media_login_required`, `media_paywall`,
`media_onboarding`, `media_no_network`, `playback_undetected`. Media scenario
diag SHALL include `listener=yes|no`.

#### Scenario: Login wall after failed start
- **WHEN** Ya.Music shows an actionable «Войти» control and playback cannot start
- **THEN** status uses `media_login_required`, not a generic `media_not_playing`

### Requirement: VLC Late Start And Batch Media Ownership
Post-scenario media cleanup SHALL re-check for late-started package-bound
playback and pause it. Sticky batch media ownership SHALL survive artifact
removal after cleanup PASSED. Foreign apps' playback MUST never be paused.
`mediaFailReason` SHALL use `musicBefore`.

#### Scenario: Late start after failed play is cleaned
- **WHEN** `play_pause_next` fails and the package starts playing afterward
- **THEN** cleanup pauses it before the next scenario, which does not return
  `already_in_use`

#### Scenario: Batch-owned playback is not already_in_use
- **WHEN** a prior scenario in the batch started media for the package
- **THEN** the next media scenario does not skip with `already_in_use`

#### Scenario: Pause control remains visible without session access
- **WHEN** targeted pause retries finish with the package pause control still visible
- **THEN** cleanup fails with `media_paused=no` even if the session list is empty

### Requirement: Foreign Playback Is Never Paused
Playback the batch never started MUST skip as `already_in_use` and MUST NOT
be paused by scenario cleanup.

#### Scenario: Pre-existing playback is foreign
- **WHEN** the package is already playing and this batch never started it
- **THEN** the scenario skips with `already_in_use` and playback is not paused
- **AND** neither group cleanup nor the final window sweep dismisses or kills the player

### Requirement: Release Media Ownership After Confirmed Close
Sticky ownership SHALL be released only after cleanup confirms playback paused
(`yes` or `n/a`) and `app_closed=yes`. If pause or close is unknown, ownership
MUST stay. Close is deferred while a later same-package media cleanup is
pending, so ownership stays until close actually runs.

#### Scenario: Ownership released after confirmed pause and close
- **WHEN** batch media is paused and the package is confirmed closed
- **THEN** later playback of that package is not treated as batch-owned

#### Scenario: Unknown close keeps ownership
- **WHEN** pause is confirmed but close is unverified
- **THEN** the batch still owns that package for a late start

### Requirement: Notification Access Off Reason
When package media controls cannot be matched and notification listener access for
Vox is off, the scenario SHALL report `notification_access_off` together with the
unmatched code visible (`package_notification_unmatched`), with a Russian UI hint
worded as a possible cause. Unattributed controls MUST still never be pressed.

#### Scenario: Listener disabled
- **WHEN** notification access is off and no package-matched shade/CC controls exist
- **THEN** outcome reason includes `notification_access_off` and
  `package_notification_unmatched`

### Requirement: Compound Report Codes Stay Visible
Exported `error`, `verifier`, `leftover`, step ids and `clock_leftovers` SHALL
split compound values on `;` and keep each part that matches the machine-code
regex. A failing part MUST be `redacted`. `cleanup_detail` MUST keep complete
codes and MUST NOT cut a code in half.

#### Scenario: Exported report keeps compound unmatched reason
- **WHEN** a scenario result carries the real runner reason
  `notification_access_off;package_notification_unmatched`
- **THEN** `format()` and `formatRedacted()` still contain both codes

#### Scenario: Personal compound part is redacted
- **WHEN** one semicolon-separated part is a personal name or free text
- **THEN** that part is `redacted` and the machine-code part remains

### Requirement: Privacy-Safe Scenario Diagnostics In Report
For non-passed scenarios the shared report SHALL include a compact `diag=` field with
privacy-safe machine tokens only (view ids, classes, control states, detected clock
state, tab count, reason codes, `listener=yes|no`). It MUST NOT include node text,
contentDescription, titles, city names, alarm labels, or contact names. The report
header SHALL include Vox `version` and `versionCode`.

#### Scenario: Failed clock step carries diag
- **WHEN** a clock scenario fails or is unsupported
- **THEN** the report line includes `diag=` without personal text

#### Scenario: Header versions
- **WHEN** a batch report is formatted
- **THEN** it includes `version=` and `versionCode=`

#### Scenario: Unknown diagnostics and free text
- **WHEN** cleanup details or diagnostics contain unknown fields or free text
- **THEN** both report formats reject those tokens while retaining valid technical fields
