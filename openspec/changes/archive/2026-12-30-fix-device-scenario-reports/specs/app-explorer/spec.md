## ADDED Requirements

### Requirement: Verified App Close Via Recents
After each Explorer app and each Scenario (or at the end of a consecutive package
group), cleanup SHALL close the tested package for real: HOME, open Recents
(`GLOBAL_ACTION_RECENTS`), dismiss that package’s task card via a11y dismiss /
close control / swipe gesture, HOME again, then
`ActivityManager.killBackgroundProcesses(pkg)`.

#### Scenario: Background is not closed
- **WHEN** the tested package is only sent HOME / backgrounded
- **THEN** cleanup does not report `app_closed=yes` with `already_background` as success

#### Scenario: HyperOS Recents card dismissed
- **WHEN** HyperOS Recents (`com.miui.home`) shows the tested package’s task card
- **THEN** cleanup dismisses only that card, verifies it is gone, and sets
  `closed_via=recents_dismiss`

#### Scenario: Vox never closed
- **WHEN** cleanup runs after a scenario
- **THEN** Vox’s own Recents card is never dismissed

### Requirement: App Close Report Honesty
Cleanup SHALL record `closed_via` (`recents_dismiss|kill_bg|none`) and set
`app_closed=yes` ONLY when the Recents card is verified absent. Otherwise `app_closed=no` with a
machine reason such as `recents_card_not_found` or `dismiss_failed`. A failed
close SHALL make the batch `COMPLETED_WITH_ERRORS`. The system MUST NOT use Clear
All and MUST NOT dismiss cards for packages not tested in the run.

#### Scenario: Failed dismiss is honest
- **WHEN** the Recents card cannot be found or dismiss fails
- **THEN** `app_closed=no`, `closed_via=none`, and cleanup is treated as failed

#### Scenario: Closed via Recents dismiss
- **WHEN** cleanup dismisses the package’s Recents card and verifies it is gone
- **THEN** `app_closed=yes` and `closed_via=recents_dismiss` (or `kill_bg` when only
  process kill completed the close)

### Requirement: Media Playback Start Strategies
Builtin media scenarios (`*.play_pause_next`, `*.notification_controls`) SHALL use
per-app strategies (VLC, Yandex Music, YouTube) with a generic fallback and
start playback by finding a play control (play / воспроизвести / слушать /
смотреть / shuffle / перемешать) or, failing that, opening library/home/feed and
tapping the first playable item, then verifying via media session or toggled
play/pause before continuing pause/next/notification steps.

#### Scenario: No visible play control uses library item
- **WHEN** the media app foreground has no play control but shows a playable list item
- **THEN** the scenario taps that item, verifies playback, and continues

#### Scenario: Missing play control after fallbacks
- **WHEN** no play control and no playable item can be activated
- **THEN** the play step is `UNSUPPORTED` with a machine reason such as `no_play_control`

### Requirement: Optional Media Next Step
For `*.play_pause_next`, when play and pause succeed but next is absent, the
scenario SHALL be `PASSED` with step `next:UNSUPPORTED`. Missing next MUST NOT
make the whole scenario `UNSUPPORTED`.

#### Scenario: Audiobook without next
- **WHEN** play and pause pass and no next control exists
- **THEN** status is `PASSED` and the next step is recorded as `UNSUPPORTED`

### Requirement: Notification Controls Status Honesty
For `*.notification_controls`, if shade pause/play/pause_again controls matched
and passed, the scenario SHALL be `PASSED`. Shade dismissal SHALL use BACK or
`GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE`. Unmatched package notifications MUST
NOT record control steps as `PASSED`.

#### Scenario: Controls passed means scenario passed
- **WHEN** shade, pause, play_notif, and pause_again all pass
- **THEN** scenario status is `PASSED` even if dismiss is best-effort

### Requirement: Prerequisite Failure Skip
Scenarios that depend on an artifact or state from a previous scenario SHALL be
`SKIPPED` with `prerequisite_failed` when that prerequisite failed.

#### Scenario: Timer stop after failed start
- **WHEN** `clocks.timer.start` failed and `clocks.timer.stop` is queued
- **THEN** stop is `SKIPPED` with `prerequisite_failed` and is not reported PASSED

### Requirement: Xiaomi Clock Tab Selection
Builtin Clock scenarios for Xiaomi/HyperOS SHALL select bottom tabs by text or
content description, falling back to selected-tab state, and MUST NOT scroll the
horizontal ViewPager to change tabs.

#### Scenario: Alarm tab without ViewPager scroll
- **WHEN** HyperOS Clock shows OriginalViewPager and bottom tabs
- **THEN** alarm tab selection taps the Будильник tab (or uses selected state) without
  horizontal ViewPager scroll

### Requirement: Xiaomi Clock Timer And Stopwatch Start
Timer start SHALL pick a duration (or preset) then press start. Stopwatch start
SHALL find start by description/id (start/старт/начать) or the large round button.

#### Scenario: Timer needs duration then start
- **WHEN** Xiaomi timer tab shows duration pickers and a start control
- **THEN** the scenario sets a duration and presses start

### Requirement: World Clock Cleanup Completeness
World-clock cleanup SHALL remove the city added by the run (long-press then delete,
or edit mode then remove, with delete confirmation) and verify it is gone. A leftover
world city SHALL make the batch `COMPLETED_WITH_ERRORS`. Alarms stay in the system
Clock app; Vox MUST NOT add Vox-owned alarm stores.

#### Scenario: World city leftover fails batch
- **WHEN** worldclock cleanup cannot remove the city added by the run
- **THEN** cleanup fails with leftover `world_city` and batch is `COMPLETED_WITH_ERRORS`

### Requirement: Gmail Search Text Entry
Gmail search scenarios SHALL tap the search bar first, re-resolve the real EditText
after focus change, then `ACTION_SET_TEXT`, falling back to IME paste or clipboard
when SET_TEXT fails.

#### Scenario: Gmail search after focus
- **WHEN** Gmail search control is not yet an EditText
- **THEN** the executor taps it, re-reads nodes, and types into the focused EditText

### Requirement: Browser Title Via Google
Builtin browser scenarios, explorer fixtures, and tests that previously used
`example.com` for open-and-read-title SHALL use `https://google.com` and verify
title "Google" or domain `google.com` via omnibox, tab title, page heading, or
WebView content after settle.

#### Scenario: Google title accepted
- **WHEN** the browser opens `https://google.com` and the omnibox or heading shows
  Google / google.com
- **THEN** verify passes
