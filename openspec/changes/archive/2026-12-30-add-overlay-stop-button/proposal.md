# Proposal: add overlay stop button

## Why

While the DroidPod-style action overlay is visible, the user has no on-screen way to fully stop the agent without taking over the UI (which only auto-pauses) or leaving the target app. App Explorer and Self-Check navigation also show the same overlay and need the same escape hatch. A TalkBack-reachable Stop control must cancel the run completely — not pause for resume.

## What Changes

1. **Stop button overlay** — a separate small touchable `TYPE_ACCESSIBILITY_OVERLAY` window (`VoxActionStop`) shown exactly while the highlight overlay chrome is session-visible; semi-transparent (~60–70% alpha) round ≥56dp forest-green button with stop icon at bottom-end above system insets; rest of screen stays touch-through.
2. **Explicit stop action** — one tap cancels the ReAct/agent job and any pending gesture/tool work, stops TTS, keeps mic off, hides highlight + stop chrome immediately, marks the Plan task `CANCELLED` (not `IN_PROGRESS` / not resume-`PAUSED`), logs `agent stopped by user (overlay button)`, speaks «Остановлено»; no retries / no follow-up LLM step; late results from the cancelled run are dropped. Distinct from auto-pause on user intervention.
3. **Cross-session coverage** — same button appears for App Explorer / Self-Check when they show the highlight overlay; stop also cancels those sessions when active.
4. **A11y / safety** — TalkBack label «Остановить агента»; Vox overlay windows (highlight + stop) excluded from `read_screen` / tap targets; agent must never click Stop; idempotent attach/detach; `safeCoerceIn` layout; WindowManager failures logged and non-fatal; hide on service unbind/destroy and HyperOS lifecycle tear-down.

## Capabilities

- `action-transparency` (MODIFIED) — stop button window, visibility coupled to overlay, stop ≠ auto-pause, a11y exclusions
- `task-plan` (MODIFIED) — `CANCELLED` Plan status for explicit overlay stop

## Impact

`:feature-a11y` (stop overlay, window policy, geometry, hooks, strings); `:core-agent` (`ActionRunState.CANCELLED`); `:app` (session stop wiring, Plan status/UI, explorer/self-check stop fan-out); unit tests. Release E2E smoke must stay deterministic. Do not merge without green `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, and `releaseE2eSmokeTest` ×2.
