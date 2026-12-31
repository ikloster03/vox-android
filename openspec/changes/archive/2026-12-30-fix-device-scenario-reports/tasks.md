# Tasks: fix-device-scenario-reports

## 1. OpenSpec

- [x] 1.1 Delta specs for `app-explorer` and `accessibility-snapshot`
- [x] 1.2 `openspec validate --strict`

## 2. Real app close

- [x] 2.1 Extend `MediaCleanupDevice` with Recents + killBackgroundProcesses
- [x] 2.2 Rewrite `closeApp` — HOME → dismiss card → HOME → kill → verify
- [x] 2.3 Report `closed_via`, honest `app_closed`; never close Vox; no Clear All
- [x] 2.4 HyperOS Recents fixtures + unit tests
- [x] 2.5 Add `KILL_BACKGROUND_PROCESSES` permission

## 3. Media start + status semantics

- [x] 3.1 Per-app / generic play start strategies
- [x] 3.2 Optional `next`; notification PASSED when controls passed
- [x] 3.3 `prerequisite_failed` for dependent scenarios
- [x] 3.4 Unit tests for media/status cases

## 4. Xiaomi Clock / Gmail / Browser

- [x] 4.1 Clock tab selection without ViewPager scroll
- [x] 4.2 Timer duration + start; stopwatch start control
- [x] 4.3 World-city cleanup removes artifact (leftover → errors)
- [x] 4.4 Gmail search focus + re-resolve + SET_TEXT fallback
- [x] 4.5 Browser URL → google.com; title/domain verify

## 5. Idle snapshots

- [x] 5.1 Gate event-driven distill on active task/explorer/scenario
- [x] 5.2 On-demand distill unchanged; unit test for idle gate

## 6. Gates

- [x] 6.1 lintDebug, testDebugUnitTest, assembleDebug
- [x] 6.2 releaseE2eSmokeTest ×2
- [x] 6.3 PR with Device Verification Checklist (not merged)
