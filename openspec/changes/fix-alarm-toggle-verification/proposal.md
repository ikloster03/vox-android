# Proposal: fix-alarm-toggle-verification

## Why

Live diagnostics from **Vox 0.26.0 (2600)** on Xiaomi 17 / Android 16 (HyperOS Clock
`com.android.deskclock`) show a non-idempotent Switch flap after
«Отмени этот будильник и поставь будильник на 13 часов 30 минут»:

1. Vox disabled one alarm (intended: prior 14:32), then **toggled the 13:30 switch
   ON and OFF several times**, left it **OFF**, and told the user the 13:30 alarm
   was enabled.
2. A mid-task click targeted bottom chrome (FAB / tab bar): spoken label
   «Отключено», overlay «Будильник», row label `20:23` — inconsistent labels and
   bounds near the bottom nav.
3. Final COMPLETED / TTS success was derived from the LLM narrative, not from a
   verified Alarm-list row `checked` state.

Root cause class: blind `ui_action` click on checkable nodes flips state; no
anti-flap; no coded alarm list goal verification; click targeting can hit
occluded bottom chrome; «отмени» must mean switch OFF (never delete without
confirm).

## What Changes

1. **Idempotent `set_toggle` / `ensure_checked`** — `ui_action` mode that resolves
   the switch for a row (time + optional subtitle), reads `isCheckable` /
   `isChecked` (and stateDescription On/Off) **before** acting, clicks only when
   current ≠ desired, re-reads, returns `{before, after, desired, verified}`.
   `read_screen` keeps / strengthens per-row `checked`.
2. **Anti-flap guard** — within one task, ≥2 flips of the same row identity block
   further flips (`toggle flap blocked`), force re-read + verification.
3. **Alarm goal verification before COMPLETED** — for
   поставь/включи/выключи/отмени будильник HH:MM, confirm the target row exists
   with the expected `checked` state (scroll if needed). On failure: one
   idempotent toggle retry or honest partial («есть, но выключен»); never claim
   success from LLM assumption. «Отмени» = OFF, not delete (delete always asks).
4. **Label / occlusion safety** — refuse clicks mapped onto bottom tabs or FAB-
   overlapped switches; one consistent human label for TTS + overlay (prefer
   row time over generic On/Off/Будильник).
5. **Clock tool / prompt guidance** — enable existing matching one-off via
   `set_toggle`; create via FAB / `set_alarm` only when absent; encode cancel-
   previous-task semantics.

## Capabilities

- `accessibility-snapshot` (MODIFIED) — checked state, occlusion-aware click
- `agent-tools` (ADDED/MODIFIED) — `set_toggle`, flap guard, alarm goal verify,
  Clock prompt hints
- `action-transparency` (ADDED) — consistent step labels for toggles
- `action-memory` (ADDED) — idempotent toggle replay

## Impact

`:feature-a11y` (policies + tests), `:app` (`AssistRuntime` / session gate),
`:core-agent` (tools + prompts), unit fixtures for Xiaomi Clock alarm list.
Honesty invariant unchanged: never fake «будильник включён». Do not merge without
green `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` /
`assembleDebug`, and `releaseE2eSmokeTest` ×2.
