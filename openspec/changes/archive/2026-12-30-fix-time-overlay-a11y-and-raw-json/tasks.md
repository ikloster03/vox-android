# Tasks: fix-time-overlay-a11y-and-raw-json

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas for agent-tools, task-plan, action-transparency, diagnostics, accessibility-snapshot
- [x] `openspec validate fix-time-overlay-a11y-and-raw-json --strict`

## 2. Time + Plan orphans
- [x] Local fast-path for pure time/date questions via `get_current_time` (no LLM)
- [x] `PlanRepository` recovers leftover `IN_PROGRESS` → `PAUSED` on load/startup
- [x] Unit tests for time fast-path and orphan recovery

## 3. Overlay crash-hardening (PR #59)
- [x] Canvas stroke is the production edge renderer; AGSL disabled / fail-closed
- [x] Wrap HighlightView create, attach/`addView`, geometry/`RoundedCorner`, full `onDraw`
- [x] Themed overlay host context; never throw out of overlay show path
- [x] Unit / policy tests for safe fallback behavior

## 4. Crash + A11y diagnostics
- [x] Persist last crash via chained `UncaughtExceptionHandler` → `last_crash.txt`
- [x] `--- Last crash ---` in `=== Vox diagnostics ===`
- [x] Diagnostics: Settings on/off AND live `service=active|NOT_ACTIVE`
- [x] `read_screen` / inactive paths return actionable rebound error (not silent `[]`)

## 5. Raw JSON leak + browser path
- [x] Detect/humanize post-action `{message,screen}` / bare `[]`; never save as assistant reply
- [x] `open_url` settles for non-empty screen when A11y live; honest unavailable payload when not
- [x] Unit tests for orchestrator fallback + sanitizers

## 6. Verification
- [x] `openspec validate fix-time-overlay-a11y-and-raw-json --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
