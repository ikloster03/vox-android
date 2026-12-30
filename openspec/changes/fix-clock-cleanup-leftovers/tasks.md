## 1. Alarm snapshot cleanup
- [x] 1.1 Persist pre-create alarm snapshot + intended time on the artifact
- [x] 1.2 Identify run-created alarm as the single new card at that time (else delete nothing)
- [x] 1.3 Selection-mode delete; disable fallback → leftover=alarm_disabled|alarm_enabled
- [x] 1.4 Keep exact-label matching; improve editor label entry diagnostics

## 2. Timer / stopwatch idle
- [x] 2.1 RUNNING / PAUSED / IDLE / UNKNOWN; only true IDLE passes stop
- [x] 2.2 After pause, press cancel/reset; reopen tab; no timer notification left
- [x] 2.3 Stopwatch pause → reset → verify zero; clock packs skip media controls

## 3. World city + app close + media + final check
- [x] 3.1 Same-run city removal verified; never remove unrecorded cities
- [x] 3.2 apps_left_open includes every unverified close
- [x] 3.3 Ya.Music / YouTube diagnostics; VLC empty kept; non-empty audio/video fixtures
- [x] 3.4 Final clock leftovers check + clock_leftovers=[…] + RU warning
- [x] 3.5 Ya.Music: accept musicActive flip + privacy-safe start diagnostics
- [x] 3.6 YouTube/audiobooks: alias evidence + attributed multi-toggle CC match (never unattributed)
- [x] 3.7 Gmail/Contacts: aliases + dismiss retry (beyond apps_left_open listing)
- [x] 3.8 Alarm/timer privacy-safe diagnostics for next device run
- [x] 3.9 Final clock check isolated so it always runs after Stop and failures

## 4. Tests and gates
- [x] 4.1 Regression tests for each item above
- [x] 4.2 openspec validate --strict; lintDebug; testDebugUnitTest; assembleDebug; releaseE2eSmokeTest ×2
- [x] 4.3 PR against main with Device Verification Checklist (no merge)
