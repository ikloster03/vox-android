## ADDED Requirements

### Requirement: Generic Post-Run Media Cleanup
After every Explorer app (single or batch) and every Scenario, regardless of category, the system SHALL run media cleanup in `finally` (including Overlay Stop, using a quick path).

#### Scenario: Cleanup after non-media category
- **WHEN** Explorer finishes mapping a browser or calendar package that opened video/audio
- **THEN** cleanup still checks that package’s PiP/floating windows and sessions and reports the cleanup fields

#### Scenario: Stop uses quick cleanup
- **WHEN** the user presses Overlay Stop mid-run
- **THEN** cleanup still attempts a bounded pause+close for the current package without long retries

### Requirement: Targeted Pause Only
Cleanup SHALL pause only media sessions of the tested package that started during that test (using the pre-test session snapshot). The system MUST NOT send untargeted global media keys (`KEYCODE_MEDIA_PAUSE` or equivalent). In-app a11y pause taps inside the target package remain allowed. If no targeted session or a11y control is available, cleanup SHALL report `media_paused=no` with reason `no_targeted_control`. Pre-existing playback MUST NOT be paused.

#### Scenario: Pre-existing music untouched
- **WHEN** music from another app was already active before the test and the tested package started no new session
- **THEN** cleanup does not pause that session and leaves it alone

#### Scenario: No targeted control
- **WHEN** the tested package started playback but session pause and in-app a11y pause both fail
- **THEN** `media_paused=no` and `cleanup_detail` includes `no_targeted_control`

### Requirement: PiP And Mini-Player Dismiss
Cleanup SHALL dismiss PiP windows (`AccessibilityWindowInfo.isInPictureInPictureMode`) and floating/mini-player windows from the tested package. YouTube miniplayer ✕ MAY exist only as one app-specific helper on top of the generic close path. VLC PiP/popup and background audio MUST be covered by the same generic path.

#### Scenario: VLC PiP dismissed
- **WHEN** VLC left a PiP or popup player after the test
- **THEN** cleanup dismisses it and `pip_left=no` when successful

### Requirement: Media Cleanup Report Fields
Each Explorer app result and Scenario result SHALL record `media_paused` (`yes|no|n/a`), `app_closed` (`yes|no`), `pip_left` (`yes|no`), `media_notification` (`gone|paused|playing|n/a`), and a short machine `cleanup_detail`.

#### Scenario: Playing leftover fails cleanup
- **WHEN** after close the tested package’s media notification still shows playing
- **THEN** `media_notification=playing`, cleanup is treated as failed, and the batch becomes `COMPLETED_WITH_ERRORS`

### Requirement: Cleanup Failure Warning
If cleanup leaves active playback (`media_notification=playing` or an unpaused session started by the test), the batch status SHALL be `COMPLETED_WITH_ERRORS` and the user SHALL hear a short spoken warning. The microphone SHALL stay off; the engine MUST NOT TTS-read all screen nodes.

#### Scenario: Spoken warning on leftover playback
- **WHEN** a batch finishes with at least one cleanup failure from leftover playback
- **THEN** the user hears a short warning and the batch status is `COMPLETED_WITH_ERRORS`

### Requirement: Media Notification Controls Builtin
Builtin packs for `local_music`, `streaming_music`, `local_video`, `streaming_video`, and `audiobooks` SHALL include a `*.notification_controls` scenario that starts playback, opens the shade with `GLOBAL_ACTION_NOTIFICATIONS`, and exercises that package’s media notification.

#### Scenario: Shade pause/play/pause
- **WHEN** `streaming_music.notification_controls` runs and a media notification for the package is present
- **THEN** pause, play, and pause again each verify paused/playing state before the shade is dismissed

### Requirement: Strict Package Shade Matching
Shade control clicks MUST match the tested package via a11y package name (strict). The system MUST NOT fall back to another app’s media notification. If the package’s media notification cannot be matched, the scenario SHALL be `UNSUPPORTED` or `SKIPPED` with a machine reason (not a failure).

#### Scenario: Unmatched shade is unsupported
- **WHEN** the shade has media controls only for a different package
- **THEN** status is `UNSUPPORTED`/`SKIPPED` with reason `package_notification_unmatched` and no foreign controls are pressed

#### Scenario: Missing notification is not a failure
- **WHEN** the shade has no media controls for the package
- **THEN** the scenario status is `UNSUPPORTED` or `SKIPPED` with a machine reason and the batch is not failed solely for that reason

### Requirement: Opportunistic Notification Controls For Any Package
After any Explorer or Scenario run for any category, when the tested package posted a media notification during that test, the system SHALL run the same shade pause/play/pause verification (unless the scenario itself was already `*.notification_controls`). Lock-screen checks remain optional and MUST be skipped when unlocked; the device MUST NOT be locked.

#### Scenario: Browser left a media notification
- **WHEN** Explorer finishes a browser package that posted a media notification during the run
- **THEN** shade notification controls are exercised for that package and recorded in `cleanup_detail`

### Requirement: Media Session Access Self-Check
Self-Check SHALL report whether Notification Listener / MediaSession access is available for media cleanup and notification scenarios. The system MUST NOT silently prompt or auto-enable the listener.

#### Scenario: Listener disabled is WARN
- **WHEN** Self-Check runs and the media notification listener is not enabled
- **THEN** the item is WARN/FAIL with a note that session-based pause/verify is limited, without opening Settings automatically
