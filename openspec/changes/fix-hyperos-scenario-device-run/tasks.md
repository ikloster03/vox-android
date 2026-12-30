# Tasks: fix-hyperos-scenario-device-run

## 1. OpenSpec + docs

- [x] 1.1 Delta specs for `app-explorer` (profile + device-run fixes)
- [x] 1.2 Document verified profile list in `AGENTS.md` / `docs/`
- [x] 1.3 `openspec validate --strict`

## 2. Device/ROM profile layer

- [x] 2.1 `DeviceRomProfile` + detector (Build + SystemProperties + app versions)
- [x] 2.2 Strategy tier: `oem_verified` / `oem_compatible_untested` / `generic`
- [x] 2.3 Strategy classes: HyperOS Clock / Recents / Media + Generic*
- [x] 2.4 Wire profile into batch/executor; report `profile` / `strategy` /
      `needs_calibration`; batch `device_profile` / `verified_profile`
- [x] 2.5 Unit tests: detection + strategy selection

## 3. Xiaomi Clock

- [x] 3.1 Selection-mode alarm delete + wrong-selection abort; pack-start stale cleanup
- [x] 3.2 Timer running verifier (ticking / controls / start gone) + mandatory cleanup
- [x] 3.3 Stopwatch start heuristics + candidate debug log
- [x] 3.4 World-city persistent leftovers + alternate city; never delete user city
- [x] 3.5 Unit fixtures for selection delete, timer, stopwatch

## 4. Recents + media

- [x] 4.1 HyperOS Recents label/alias/partial match + horizontal scroll
- [x] 4.2 Final batch sweep + `apps_left_open` + foreground package tracking
- [x] 4.3 VLC Audio/Треки / Video + empty `no_local_media`; Ya.Music «Моя волна»
- [x] 4.4 Control Center media controls (`miui.systemui.plugin` / quick settings)
- [x] 4.5 Unit fixtures for Recents, empty VLC, Control Center

## 5. Gates

- [x] 5.1 lintDebug, testDebugUnitTest, assembleDebug
- [x] 5.2 releaseE2eSmokeTest ×2
- [x] 5.3 PR against main with Device Verification Checklist (do not merge)
