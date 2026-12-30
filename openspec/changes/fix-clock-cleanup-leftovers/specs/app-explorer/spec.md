## ADDED Requirements

### Requirement: Alarm Cleanup By Snapshot Diff
Alarm create SHALL persist a fingerprint of the alarm list before creation and the
intended time. Cleanup SHALL treat a run-created alarm as the single new card
versus that snapshot at the intended time. When the diff is not exactly one card,
cleanup MUST NOT delete or toggle any alarm. Exact-label matching SHALL remain
required when a label is present.

#### Scenario: Unlabelled alarm found by diff
- **WHEN** create fails after an unlabeled card appears at the intended time
- **THEN** cleanup identifies that single new card via the pre-create snapshot

#### Scenario: Ambiguous diff deletes nothing
- **WHEN** zero or more than one new card appears at the intended time
- **THEN** cleanup deletes nothing and reports an enabled leftover

### Requirement: Alarm Disable Fallback
After selection-mode delete fails, when the run-created card is positively
identified, cleanup SHALL switch that alarm OFF, verify it is off, and report
`leftover=alarm_disabled`. An enabled leftover SHALL be `leftover=alarm_enabled`.
User alarms MUST never be deleted or toggled.

#### Scenario: Delete fails then disable
- **WHEN** selection delete fails but the card is uniquely identified
- **THEN** the alarm is switched off and leftover is `alarm_disabled`

### Requirement: Strict Timer And Stopwatch Idle
Timer and stopwatch stop SHALL distinguish `RUNNING`, `PAUSED`, `IDLE`, and
`UNKNOWN`. Only `IDLE` (duration picker or presets back, with no resume / reset /
cancel control) MAY pass. `PAUSED` and `UNKNOWN` MUST fail. After pausing, the
routine SHALL press cancel/reset/stop, reopen the tab, and re-verify. A leftover
timer notification MUST fail the stop.

#### Scenario: Paused timer is not idle
- **WHEN** the timer shows resume and cancel after pause
- **THEN** stop does not report `clock_idle` until cancel returns true idle

#### Scenario: Stopwatch reset to zero
- **WHEN** stopwatch stop runs
- **THEN** it pauses, resets, and verifies a zero readout

### Requirement: Clock Scenarios Skip Media Controls
Clock package scenarios SHALL NOT run media notification controls or pause
playback attributed to the clock's ongoing notification. Foreign playback MUST
never be paused.

#### Scenario: Deskclock cleanup skips media
- **WHEN** media cleanup runs for `com.android.deskclock`
- **THEN** notification controls are not pressed and `media_paused` stays `n/a`
  unless a real media session of that package started during the test

### Requirement: Same-Run World City Removal
World-clock cleanup SHALL remove the city recorded by this run in the same run
and verify it is gone. A city Vox did not record MUST NOT be removed.

#### Scenario: City removed in the same run
- **WHEN** `add_city` recorded a city
- **THEN** cleanup removes that city and clears the leftover record

### Requirement: Unverified Closes Listed In Apps Left Open
`apps_left_open` SHALL include every package whose closing was not verified
(`app_closed` is not `yes`), in addition to any Recents cards still present after
the final sweep.

#### Scenario: Unverified close listed
- **WHEN** Gmail reports `app_closed=no` even if the sweep finds no card
- **THEN** Gmail appears in `apps_left_open`

### Requirement: Final Clock Leftovers Check
Before the batch ends (including after Stop and after failures), the system SHALL
reopen Clock and verify that no run-created alarm, timer, stopwatch, or city
remains, retrying cleanup a bounded number of times. The report header SHALL
include `clock_leftovers=[…]`. Any remaining leftover SHALL set
`COMPLETED_WITH_ERRORS` and speak one short Russian warning naming it.

#### Scenario: Leftover alarm spoken
- **WHEN** the final check still finds a run-created alarm
- **THEN** `clock_leftovers` lists it, batch status is `COMPLETED_WITH_ERRORS`,
  and a short Russian warning is spoken

### Requirement: VLC Empty Versus Permission Codes
VLC `no_local_media` SHALL be reported when the library is confirmed empty
(owner-confirmed on the 2026-12-30 device run). Permission or onboarding screens
without a readable library after skip attempts SHALL use
`media_permission_blocked` or `media_library_unread`, not `no_local_media`.

#### Scenario: VLC permission wall
- **WHEN** VLC shows a permission screen and no library list after skip attempts
- **THEN** the status is `UNSUPPORTED` with `media_permission_blocked`, not
  `no_local_media`

### Requirement: VLC Non-Empty Library Fixtures
Non-empty VLC audio and video paths SHALL be covered by fixtures for play, pause,
notification controls, and cleanup. Ya.Music and YouTube start paths SHALL keep
seeking attributable in-app controls; unattributed shade controls MUST NOT be
pressed.

#### Scenario: VLC non-empty audio and video
- **WHEN** VLC has a local track and a local video
- **THEN** play/pause, notification controls, and cleanup succeed for both
  `local_music` and `local_video`
