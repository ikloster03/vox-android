# Proposal: Explorer / Scenarios media cleanup + notification controls

## Why

After Explorer or Scenarios finish with **any** package (not only media categories), leftover PiP, mini-players, floating video windows, or background audio can keep playing and confuse TalkBack users. Cleanup must be generic for every tested package, with YouTube ✕ / VLC helpers only as extras.

Blind users also need a safe way to verify **media notification / shade widgets** (play, pause, next) for music, video, audiobooks, and VLC — without TTS-reading all screen nodes.

## What Changes

1. **Mandatory post-run media cleanup** (single + batch Explorer; every Scenario) in `finally`, including Stop (quick path):
   - Snapshot media sessions / `isMusicActive` **before** the run; never pause pre-existing playback.
   - Pause sessions started during the test (MediaSession transport → media key → a11y pause).
   - Close the app (BACK then HOME).
   - Dismiss PiP (`AccessibilityWindowInfo.isInPictureInPictureMode`) and floating/mini-player windows for that package; YouTube miniplayer ✕ is one helper on top of generic close.
   - Verify the package’s media notification is `gone|paused` (not playing). Report `media_paused`, `app_closed`, `pip_left`, `media_notification`, `cleanup_detail`.
   - Cleanup failure → batch `COMPLETED_WITH_ERRORS` + short spoken warning. Mic stays off; never TTS all nodes.

2. **Builtin `*.notification_controls`** for `local_music`, `streaming_music`, `local_video`, `streaming_video`, `audiobooks` (covers VLC when assigned as local/streaming video): open shade via `GLOBAL_ACTION_NOTIFICATIONS`, find that package’s media controls by a11y, pause/play/pause with MediaSession + `isMusicActive` + toggled descriptions. Missing notification → `UNSUPPORTED`/`SKIPPED`, not failure. Lock-screen check optional and skipped when unlocked (never lock the device).

3. **Optional Self-Check** for notification-listener / media-session access (no silent prompt).

4. Unit fixtures: shade snapshots for YouTube, VLC, Ya.Music, audiobook player; generic unknown-app video; PiP/miniplayer cleanup policy tests.

## Capabilities

- `app-explorer` (modify) — cleanup contract, report fields, media notification builtins

## Impact

`:app` (cleanup runner, Android device, packs, executors, Self-Check, tests), `:feature-a11y` (window/PiP helpers if needed), OpenSpec. Release E2E stays deterministic.

## Out of scope

- Silently enabling Notification Listener for the user
- Locking the device to force a lock-screen media widget test
- Pausing unrelated / pre-existing playback
