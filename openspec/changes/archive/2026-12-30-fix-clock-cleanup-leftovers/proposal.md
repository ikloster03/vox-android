# Proposal: Fix clock cleanup leftovers after HyperOS device run

## Why

Owner Xiaomi 17 / HyperOS 3.0.303.0 / Android 16 / TalkBack device run
(2026-12-30 14:34) left enabled alarms, a paused timer reported as stopped, a
stopwatch leftover, an unremoved world city, and dishonest `apps_left_open=[]`
despite Gmail/Contacts `app_closed=no`. False success claims matter most for a
blind TalkBack user.

## What Changes

1. **Alarm cleanup by snapshot** — persist the alarm list before create and the
   intended time; a run-created alarm is the single new card at that time.
   Ambiguous diffs delete nothing. Keep exact-label matching from 8baf481.
   Delete via long-press selection; if delete fails but the card is identified,
   switch it OFF and report `leftover=alarm_disabled` (enabled leftover =
   `alarm_enabled`).
2. **Timer/stopwatch states** — distinguish RUNNING / PAUSED / IDLE / UNKNOWN.
   Only true IDLE (duration picker or presets, no resume/reset/cancel) passes.
   After pause, press cancel/reset and re-verify after reopening the tab.
3. **Clock vs media** — clock scenarios never run media notification controls;
   foreign playback is never paused.
4. **World city** — remove the city recorded in the same run and verify.
5. **App close honesty** — `apps_left_open` lists every package whose close was
   not verified.
6. **Media start diagnostics** — improve Ya.Music / YouTube start paths and keep
   VLC empty-library as `no_local_media` (confirmed empty on the 2026-12-30 run).
   Cover non-empty VLC audio and video (play, pause, notification controls,
   cleanup) with fixtures for the owner's next run after adding media. Never
   press unattributed media controls.
7. **Final clock check** — reopen Clock before batch end; report
   `clock_leftovers=[…]`; leftover → `COMPLETED_WITH_ERRORS` + short RU warning.

## Capabilities

- `app-explorer` (modify) — clock cleanup, report honesty, media diagnostics

## Impact

`:app` scenarios + mediacleanup + report formatters/tests, OpenSpec.

## Out of scope

- On-device verification by this agent / merge
- Calibrating non-HyperOS skins beyond generic
