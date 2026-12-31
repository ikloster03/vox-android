# AGENTS.md — Vox Android

Rules for AI agents and developers working in this repository.

## Always do first

1. **OpenSpec** — for new features or large behavior changes, follow `openspec/AGENTS.md`:
   proposal → delta specs → tasks → implementation → archive.
   Read `openspec/project.md` and the relevant `openspec/specs/<capability>/spec.md` before coding.
2. **CodeGraph** — before broad `find`/`grep` crawls across modules, use the code graph:
   - Build/update: `./scripts/codegraph.sh` (or `npx --yes @colbymchenry/codegraph init` then `codegraph index`)
   - Config: `codegraph.json` (Kotlin multi-module excludes for `build/`, `.gradle/`, …)
   - MCP (Cursor): `.cursor/mcp.json` → prefer `codegraph_explore` / graph queries over reading whole trees
   - Index cache `.codegraph/` is gitignored — never commit it
3. **Conventional Commits** — every commit and PR title: `type(scope): summary`  
   Allowed types: `feat`, `fix`, `refactor`, `perf`, `test`, `docs`, `chore`, `ci`, `build`, `style`, `revert`.  
   Local check: `npx commitlint --edit` (see `commitlint.config.cjs`). CI validates PR title + commits.

## Do not break

- Release APK signing via GitHub Secrets `VOX_KEYSTORE_*` in `.github/workflows/release.yml`
- TalkBack coexistence (semantic a11y actions; no fighting focus)
- Confirmation gate for sensitive tools; honest tool results (no fake «отправлено»)
- Anti-flap **Release E2E** suite — must stay deterministic (mocked LLM/weather, no `Thread.sleep` races, no emulators)
- Standing product invariants below (overlay/A11y/STT/Plan/UI) — see **Stability & Regression-Prevention Rules**

## Stability & Regression-Prevention Rules

Derived from fix history (PRs #1–#63). Apply on every coding session and PR. Prefer root-cause fixes over stacked heuristics.

### Root Cause Before Guards

- Confirm hypotheses against exact log lines or code before patching.
- `runCatching` / `try` guards are allowed only if they log the exception + stack trace and leave a visible/diagnosable state — never silently swallow errors (e.g. an unattached overlay).
- If a bug recurs in the same area, fix the underlying class of bug instead of stacking heuristics.

### Pre-Layout & OEM / HyperOS Defensive Coding

- `TYPE_ACCESSIBILITY_OVERLAY` must use the `AccessibilityService` context + `WindowManager` (never `applicationContext`) with a themed `ContextThemeWrapper`.
- All overlay/view geometry must be safe for `0px` / `1px` sizes and empty `coerceIn` ranges (`max < min`).
- Experimental or OEM-sensitive APIs (e.g. AGSL `RuntimeShader`) must stay behind a feature flag with a working Canvas fallback.
- Accessibility window selection must exclude own windows, SystemUI, IME, and OEM overlay plugins (e.g. MIUI / HyperOS plugins).
- **Scenario OEM profiles** — device/ROM strategies are keyed by profile (see
  `docs/device-rom-profiles.md`). Only **HyperOS 3.0.303.0** (Xiaomi 17) is
  `oem_verified` for Clock / Recents / Control Center media. Same HyperOS
  major or minor → `oem_compatible_untested`; other skins → conservative `generic`
  (abort on ambiguity). Report `profile=`, `strategy=`, and
  `needs_calibration=` on non-verified failures. Keep OEM routines in
  `HyperOs*Strategy` / `Generic*Strategy` classes.

### Agent Output Contracts & Post-Action Verification

- All chat and TTS replies must pass through the output sanitizer — never leak raw JSON, `pkg=`, node IDs, screen dumps, or synthetic history markers. Add a leak regression test when changing tool result formats.
- Never claim a device action succeeded when `tools=[]`.
- Verify the **goal state** after UI actions (e.g. Telegram send: input box cleared **and** no attachment sheet open; alarms: verified on screen, not trusting `EXTRA_SKIP_UI`), with at most one bounded recovery retry and an honest partial status on failure.
- For messengers, email, tasks, and notes, correlate goal evidence with the **task/action start time** (`taskStartedAt` / `sendStartedAt`): occurrence count alone is not enough when an older identical item can appear (virtualized lists, prior sends). Prefer `GoalTimestampVerifier` — UI time/date cues (`HH:mm`, «только что», «вчера», date headers) or structured `createdAtMs`/`updatedAtMs` must fall in `[taskStartedAt - 60s .. now + 60s]` (with minute-display slack). Reject stale matches from earlier hours / yesterday; log `beforeCount`, `afterCount`, `latestMsgTime`, `matchesTaskWindow`, `composerEmpty`.
- Derive Plan task status (`COMPLETED` / `PAUSED` / `FAILED`) from explicit turn results, never side flags like `recordActionMemory`. On startup, recover orphaned `IN_PROGRESS` tasks to `PAUSED`.

### Lifecycle & Standing Vox Invariants

- Overlay removes immediately in `finally` on pause / cancel / delete / completion / error; invisible to TalkBack; auto-pause only on real user intervention (not programmatic scroll).
- Microphone / STT listens **only** while the assistant is open and the user is entering a task; stops immediately on close / background / text input; never auto-restarts after TTS or task completion.
- Clear `VoxAccessibilityService.instance` on `onUnbind` / `onDestroy` and report `service=active|NOT_ACTIVE` separately from Android Settings state.
- Confirmation policy: explicit channel → no ask; channel-less with configured default app → no ask; channel-less without default app → ask; **delete** → always ask. Never read all screen nodes aloud unless asked.
- UI invariants: dark forest-green `MaterialTheme.colorScheme`, compact ≤2-line rows, trash icon delete with confirmation, bottom-right FAB above floating nav pill, `VoxQuickAddSheet` above keyboard.

### Diagnostics & Regression Testing

- Keep `LastCrashStore` (`--- Last crash ---`) and a recent deduplicated log tail in diagnostics, free of secrets.
- Every fixed device bug **MUST** add a unit regression test reproducing the exact failure condition (e.g. `screenW=1`, late Send button, duplicate labels, empty range).
- Green CI (`lintDebug`, `testDebugUnitTest`, `assembleDebug`, `releaseE2eSmokeTest` ×2) is necessary but **not** proof of device stability. PRs touching overlay, A11y, STT/TTS, messaging, or Plan must include a short **Device Verification Checklist** in the PR description (see below).

## Device Verification Checklist (PR descriptions)

For PRs that touch overlay, A11y, STT/TTS, messaging, or Plan, paste this block into the PR body and mark what was / was not run on device. Review happens on the PR only — do not merge without an honest checklist when those surfaces change.

```markdown
### Device Verification Checklist
Target: Xiaomi 17 / Android 16 / HyperOS / TalkBack

- [ ] Overlay attach / geometry (incl. tiny or pre-layout bounds)
- [ ] TalkBack coexistence (no focus fight; overlay not announced)
- [ ] STT mic lifecycle (starts only while assistant open + entering task; stops on close/background/text)
- [ ] Messaging / Telegram goal-state verify (honest partial on failure)
- [ ] Plan status + orphaned IN_PROGRESS → PAUSED on startup
- [ ] Still needs on-device verification: _list gaps_
```

## Verification commands

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
./gradlew releaseE2eSmokeTest   # anti-flap release gate (run ≥2× locally when touching voice/agent/STT)

# Kotlin quality ratchet (Detekt complexity + ktlint format; baselined legacy findings)
./gradlew kotlinQualityCheck
./gradlew writeQualityCliClasspaths && python3 scripts/test_kotlin_quality_ratchet.py

# Explicit baseline regeneration only (never part of normal check / CI) — review the diff
./gradlew generateKotlinQualityBaselines
```

Pinned versions: Detekt `1.23.8`, ktlint `1.5.0` (via ktlint-gradle `12.1.2`). Compose /
Gradle DSL naming and Composable long-parameter exceptions live in
`config/detekt/detekt.yml` + root `.editorconfig` (config, not baseline entries).
Baselines: `config/detekt/baselines/*-debug.xml`, `config/ktlint/baselines/*.xml`.
See `config/quality/BASELINE_REGENERATION.md` and `config/quality/fixtures/README.md`.

Release workflow runs `releaseE2eSmokeTest` **before** assembling/publishing the APK. Treat green CI as necessary, not sufficient, for overlay / A11y / STT / messaging / Plan changes — complete the Device Verification Checklist on the PR.

## Module map (short)

See README / `openspec/project.md`: `:app`, `:core-data`, other `:core-*`, `:feature-voice-assistant`, `:feature-a11y`.

## Architecture decisions

Versioned ADRs and the CURRENT vs TARGET dependency index live under
[`docs/architecture/`](docs/architecture/README.md). Read them before placing new
execution policy or changing module boundaries. Local/CI review:
`./scripts/check-architecture-adrs.sh`. Dependency fitness (Konsist + module graph):
`./scripts/check-architecture-fitness.sh`.

## Cursor rules

Project rules live under `.cursor/rules/` (OpenSpec + CodeGraph + commits). Keep them in sync with this file.

## Independent model review

For any LLM-generated code, follow [CONTRIBUTING.md](CONTRIBUTING.md) and require a different model family to complete the [review checklist](docs/llm-review.md) on the final diff before merge.
