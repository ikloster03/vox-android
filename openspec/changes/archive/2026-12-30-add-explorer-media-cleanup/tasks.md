## 1. Spec & models
- [x] 1.1 OpenSpec proposal / design / delta for media cleanup + notification controls
- [x] 1.2 Pure `MediaCleanup*` models, policy, notification matchers
- [x] 1.3 Report fields on explorer + scenario results (`media_paused`, `app_closed`, `pip_left`, `media_notification`, `cleanup_detail`)

## 2. Device + runner
- [x] 2.1 `MediaCleanupDevice` + `AndroidMediaCleanupDevice` (sessions, keys, a11y, PiP, shade, YouTube/VLC helpers)
- [x] 2.2 Minimal `NotificationListenerService` + Self-Check capability (no silent prompt)
- [x] 2.3 `MediaCleanupRunner` with before-snapshot and quick Stop path

## 3. Wire into runners
- [x] 3.1 Explorer single + batch `finally` cleanup for every package
- [x] 3.2 Scenario batch `finally` / per-item cleanup for every package
- [x] 3.3 Cleanup failure → `COMPLETED_WITH_ERRORS` + short spoken warning; formatters updated

## 4. Notification builtins
- [x] 4.1 `$category.notification_controls` for music/video/audiobooks (+ VLC via video categories)
- [x] 4.2 Deterministic executor: shade open → pause/play/pause verify → dismiss shade
- [x] 4.3 Missing notification → UNSUPPORTED/SKIPPED; optional lock-screen skipped when unlocked

## 5. Tests & gates
- [x] 5.1 Unit tests + fixtures (YouTube, VLC, Ya.Music, audiobook, unknown-app video)
- [x] 5.2 `openspec validate --strict` (warnings only on long requirement text)
- [x] 5.3 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 5.4 `./gradlew releaseE2eSmokeTest` ×2
- [x] 5.5 Commit, push, update PR #79 (do not merge)
