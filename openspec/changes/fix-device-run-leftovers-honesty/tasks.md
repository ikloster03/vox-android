## 1. OpenSpec
- [x] 1.1 proposal.md / tasks.md / delta spec
- [x] 1.2 `openspec validate --strict`

## 2. Clock recovery and idle
- [x] 2.1 Alarm tab: exit selection/dialog, wait/retry, already-on-alarm counts
- [x] 2.2 Stopwatch: positive idle + reset-effect verify; UNKNOWN never passes
- [x] 2.3 World city: fix SKIPPED cleanup path; cleanup reason on report; batch-start stale cities

## 3. Recents / media / notifications
- [x] 3.1 Contacts: absent card + not foreground + no window → distinct truthful state
- [x] 3.2 Yandex Music: session play + distinct fail reason codes
- [x] 3.3 VLC video detection + cleanup pause after failed start; batch already_in_use guard
- [x] 3.4 notification_access_off when listener off + unmatched

## 4. Report diagnostics
- [x] 4.1 Privacy-safe diag= on non-passed scenarios
- [x] 4.2 Vox version + versionCode in report header

## 5. Tests and gates
- [x] 5.1 Regression tests per item (incl. negative: unknown stopwatch, unrecorded city, unmatched control, no personal text)
- [x] 5.2 lintDebug, testDebugUnitTest, assembleDebug, releaseE2eSmokeTest ×2
- [x] 5.3 Draft PR vs main with Device Verification Checklist (no merge)
