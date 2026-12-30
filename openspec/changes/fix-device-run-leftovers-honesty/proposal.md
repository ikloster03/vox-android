# Proposal: Device-run leftovers honesty (2026-12-30 23:53 MSK)

## Why

Owner Xiaomi 17 / HyperOS 3.0.303.0 / Android 16 / TalkBack device run
(2026-12-30 23:53 MSK, build with #82 `clock_leftovers`) left stopwatch and
world city leftovers, failed to find the alarm tab, left Contacts open, missed
Yandex Music / VLC video playback, and reported generic
`package_notification_unmatched` while notification access was off. False claims
and leftovers matter most for a blind TalkBack user.

## What Changes

1. **Alarm tab recovery** — bounded back/relaunch/wait; exit selection mode /
   dialogs; treat already-on-alarm-page as success even without a selected tab
   node; never give up while another clock tab is visible without retry.
2. **Stopwatch idle** — positive idle (zero readout, no tick across two samples,
   no resume/reset); verify reset changed the readout; `UNKNOWN` never passes.
3. **World city cleanup** — fix skip/requireDeletable paths that produce
   `cleanup=SKIPPED leftover=world_city` without a reason; put the cleanup reason
   code on the report line; batch-start cleanup removes cities recorded by earlier
   runs; never delete an unrecorded city.
4. **Contacts / Recents honesty** — when no card exists and the app is not
   foreground and has no window, report a distinct truthful state (not
   `closed_via=recents`).
5. **Yandex Music** — try package-bound media session play; separate reason codes
   for not_started / login / paywall / onboarding / no_network /
   playback_undetected.
6. **VLC video detection** — stronger playback evidence; cleanup always confirms
   pause even when start was judged failed; `already_in_use` must not fire for
   playback this batch started.
7. **Notification access** — when listener is off and controls are unmatched,
   report `notification_access_off` with a short RU UI hint; never press
   unattributed controls.
8. **Report evidence** — privacy-safe `diag=` for non-passed scenarios (view ids,
   classes, control states, clock state, tab count, reason codes — no personal
   text); header includes Vox `version` and `versionCode`.

## Capabilities

- `app-explorer` (modify) — clock / recents / media scenario honesty + report

## Impact

`:app` scenarios, mediacleanup, report formatters/tests, OpenSpec.

## Out of scope

- On-device verification by this agent / merge
- Calibrating non-HyperOS skins beyond generic
- Enabling notification access automatically
