# Proposal: fix-time-overlay-a11y-and-raw-json

## Why

Live diagnostics from Vox 0.22.0 on Xiaomi 17 / Android 16 (API 36, HyperOS) show four user-facing failures:

1. **Time questions hang / leave Plan stuck «Активна»** — «Скажи сколько сейчас времени» went through a full ReAct LLM turn (and can stall on HYBRID MediaPipe load). After a process death the Plan row stays `IN_PROGRESS` forever.
2. **Immediate process crash when A11y is active** — with Accessibility toggled on, the first `ActionStep: RUNNING` → `ActionHighlightOverlay.show()` kills the process (`highlight overlay host created` then fresh log buffer). When the service is inactive the overlay only logs `skip — service not active` and does not crash. AGSL `RuntimeShader` / geometry / uncaught `onDraw` paths from PR #59 are the crash surface; crash stacks are lost because there is no persisted last-crash file. Diagnostics also report `Accessibility: on` while `VoxAccessibilityService.instance == null`, and `read_screen` returns silent `[]`.
3. **Raw tool JSON in chat** — final assistant text can be `{"message":"Открыл…","screen":[]} []` when the LLM returns empty content and `fallbackFromTools` / sanitizers fail to treat post-action JSON as a dump.
4. **Browser quote path** — `open_url` → `wait_for` → `read_screen` must settle / surface clear A11y-disconnected errors instead of empty screens when the service is dead.

## What Changes

1. **Deterministic time** — answer pure time/date questions via local `get_current_time` without an LLM round-trip; keep prompt clock injection for other turns.
2. **Orphan Plan recovery** — on `PlanRepository` load / app start, rewrite leftover `IN_PROGRESS` → `PAUSED` with a clear crash/restart note.
3. **Overlay crash-hardening** — disable unsafe AGSL draw on the production path (Canvas stroke primary); wrap attach / geometry / `onDraw` so overlay failures never kill the process; themed overlay host context; guard `RoundedCorner` / `addView`.
4. **Persistent crash diagnostics** — `UncaughtExceptionHandler` → `last_crash.txt`; `--- Last crash ---` section in Vox diagnostics; clear/rotate cleanly.
5. **A11y live vs settings** — diagnostics report both; `read_screen` / `wait_for` / `ui_action` return actionable rebound errors when Settings=on but `instance == null`.
6. **No raw tool JSON as replies** — broaden dump detection; humanize `message` from post-action payloads; never persist/speak concatenated JSON/`[]`.
7. **`open_url` settle** — wait for non-empty screen when A11y is live; honest payload when it is not.

## Capabilities

- `agent-tools` (MODIFIED) — time fast-path, no raw JSON replies
- `task-plan` (MODIFIED) — orphan `IN_PROGRESS` recovery
- `action-transparency` (MODIFIED) — overlay must never crash the process
- `diagnostics` (MODIFIED) — last crash + A11y bind state
- `accessibility-snapshot` (MODIFIED) — disconnected service errors vs silent `[]`

## Impact

`:core-agent`, `:core-debug`, `:feature-a11y`, `:app` (+ unit / Release E2E). Do not merge without green `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, and `releaseE2eSmokeTest` ×2.
