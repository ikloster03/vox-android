## 1. OpenSpec
- [x] 1.1 proposal.md / tasks.md / delta spec
- [x] 1.2 `openspec validate --strict`

## 2. Clock recovery and idle
- [x] 2.1 Alarm tab: exit selection/dialog, wait/retry, already-on-alarm counts
- [x] 2.2 Stopwatch: positive idle (zero or labelled start on confirmed page); blank ≠ idle; resetEffect ignores empty before
- [x] 2.3 World city: fix SKIPPED cleanup path; cleanup reason on report; batch-start stale cities
- [x] 2.4 Clock tabs: tap when present/unselected; content-only only without tab strip; no cross-tab pause/zero matches

## 3. Recents / media / notifications
- [x] 3.1 Recents: closed only after full scan + `isProcessRunning==false`; else `not_in_recents_unverified` + apps_left_open; Contacts Phone/Телефон/Контакты; privacy-safe cards/scan_end/process
- [x] 3.2 Yandex Music: try play first; blockers only after fail on actionable whole-word walls; `listener=no` in diag; no unbound media keys; do not claim fixed on device
- [x] 3.3 VLC: late-start cleanup poll; sticky batch media ownership; `musicBefore` in mediaFailReason; foreign never paused
- [x] 3.4 notification_access_off as possible cause + unmatched code visible; soft RU hint

## 4. Report diagnostics
- [x] 4.1 Privacy-safe diag= on non-passed scenarios
- [x] 4.2 Vox version + versionCode in report header

## 5. Tests and gates
- [x] 5.1 Regression tests per review blocker (unverified close restored; blank/wrong-tab/unlabelled pause; cross-tab; Ya Plus banner; late video batch sequence; musicBefore; hint wording)
- [x] 5.2 lintDebug, testDebugUnitTest, assembleDebug, releaseE2eSmokeTest ×2 on final head
- [x] 5.3 Draft PR updated vs main with Device Verification Checklist (no merge, no archive)

## 6. Round 3 review
- [x] 6.1 Compound report codes: split `;`, validate each part, keep `notification_access_off;package_notification_unmatched`; clip `cleanup_detail` on token bounds
- [x] 6.2 Real `BuiltinScenarioExecutor` + batch session late-video test and never-started `already_in_use` (must not pause)
- [x] 6.3 Release sticky media ownership after confirmed pause+close; keep when close/pause unknown
- [x] 6.4 Gates on final head: openspec validate --strict, commitlint, lintDebug, testDebugUnitTest, assembleDebug, releaseE2eSmokeTest ×2
- [x] 6.5 Draft PR body updated; no merge, no archive

## 7. Review follow-up
- [x] 7.1 Protect pre-existing playback from group close and final window sweep
- [x] 7.2 Act on the first late session and reject an unconfirmed pause or interrupted close verification
- [x] 7.3 Filter exported diagnostics and cleanup details in both report formats
- [ ] 7.4 Repeat releaseE2eSmokeTest twice and complete device verification on the updated head
