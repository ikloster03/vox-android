## ADDED Requirements

### Requirement: Generic Post-Run Media Cleanup
After every Explorer app (single or batch) and every Scenario, regardless of category, the system SHALL run media cleanup in `finally` (including Overlay Stop, using a quick path). Cleanup SHALL: (1) pause only playback / media sessions started during that test for the tested package; (2) close the app with BACK then HOME; (3) dismiss PiP windows (`AccessibilityWindowInfo.isInPictureInPictureMode`) and floating/mini-player windows from that package; (4) verify the package’s media notification is gone or paused. Pre-existing playback MUST NOT be paused. YouTube miniplayer ✕ handling MAY exist only as one app-specific helper on top of the generic logic. VLC PiP/popup and background audio MUST be covered by the same generic path.

#### Scenario: Cleanup after non-media category
- **WHEN** Explorer finishes mapping a browser or calendar package that opened video/audio
- **THEN** cleanup still checks that package’s PiP/floating windows and sessions and reports the cleanup fields

#### Scenario: Pre-existing music untouched
- **WHEN** music from another app was already active before the test and the tested package started no new session
- **THEN** cleanup does not send media pause keys and leaves the pre-existing session alone

#### Scenario: Stop uses quick cleanup
- **WHEN** the user presses Overlay Stop mid-run
- **THEN** cleanup still attempts a bounded pause+close for the current package without long retries

### Requirement: Media Cleanup Report Fields
Each Explorer app result and Scenario result SHALL record `media_paused` (`yes|no|n/a`), `app_closed` (`yes|no`), `pip_left` (`yes|no`), `media_notification` (`gone|paused|playing|n/a`), and a short machine `cleanup_detail`. If cleanup leaves active playback (`media_notification=playing` or unpaused session started by the test), the batch status SHALL be `COMPLETED_WITH_ERRORS` and the user SHALL hear a short spoken warning. The microphone SHALL stay off; the engine MUST NOT TTS-read all screen nodes.

#### Scenario: Playing leftover fails cleanup
- **WHEN** after close the tested package’s media notification still shows playing
- **THEN** `media_notification=playing`, cleanup is treated as failed, and the batch becomes `COMPLETED_WITH_ERRORS`

### Requirement: Media Notification Controls Builtin
Builtin packs for `local_music`, `streaming_music`, `local_video`, `streaming_video`, and `audiobooks` SHALL include a `*.notification_controls` scenario that: starts playback in the app; opens the notification shade with `GLOBAL_ACTION_NOTIFICATIONS`; finds that package’s media notification controls via a11y (package / contentDescription for pause/play/next); presses pause, play, pause again verifying via MediaSession `PlaybackState`, `isMusicActive`, and toggled button description; then dismisses the shade. Next/previous is optional; when used, metadata change MUST be verified then playback paused. If no media notification appears, the scenario SHALL be `UNSUPPORTED` or `SKIPPED` with a reason (not a failure). An optional lock-screen check SHALL be skipped when the device is unlocked; the scenario MUST NOT lock the device.

#### Scenario: Shade pause/play/pause
- **WHEN** `streaming_music.notification_controls` runs and a media notification for the package is present
- **THEN** pause, play, and pause again each verify paused/playing state before the shade is dismissed

#### Scenario: Missing notification is not a failure
- **WHEN** the shade has no media controls for the package
- **THEN** the scenario status is `UNSUPPORTED` or `SKIPPED` with a machine reason and the batch is not failed solely for that reason

### Requirement: Media Session Access Self-Check
Self-Check SHALL report whether Notification Listener / MediaSession access is available for media cleanup and notification scenarios. The system MUST NOT silently prompt or auto-enable the listener.

#### Scenario: Listener disabled is WARN
- **WHEN** Self-Check runs and the media notification listener is not enabled
- **THEN** the item is WARN/FAIL with a note that session-based pause/verify is limited, without opening Settings automatically
