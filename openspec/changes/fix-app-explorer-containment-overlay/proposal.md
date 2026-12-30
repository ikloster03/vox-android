# Proposal: Fix App Explorer containment, overlay, and return-to-Vox

## Why

On HyperOS 3 / Android 16 (Xiaomi), App Explorer Mode escapes the target app: it taps SystemUI/IME nodes and status-bar coordinates, spams `global_back` into the launcher or browser, never shows the action overlay while exploring, and leaves the user outside Vox when exploration ends. These are product-breaking containment and lifecycle bugs.

## What Changes

1. **Strict target-package containment** — wait for `targetPackage` in the foreground after launch; filter interactive nodes/windows to that package only; refuse clicks (and blind gesture taps) on SystemUI / IME / launcher / system-bar bounds; track navigation depth so Back is never pressed at the root screen; recover from package exits with at most one Back then `openApp(targetPackage)` (never spam Back); stop as `PARTIAL` after two failed recoveries.
2. **Explorer overlay lifecycle** — turn ON `ActionHighlightOverlay` while exploration runs (status banner «Исследую …» + current element highlight); always turn OFF in `finally` on pause/stop/cancel/finish/error.
3. **Return to Explored Apps + completion report** — after overlay hide, deep-link `MainActivity` to «Исследователь приложений» (`FLAG_ACTIVITY_NEW_TASK | SINGLE_TOP | CLEAR_TOP`, handle `onNewIntent`); show a clear completion banner and speak one short TTS sentence (never dump all nodes).

## Capabilities

- `app-explorer` (modify) — containment, overlay lifecycle, completion return/report

## Impact

`:feature-a11y` (guard, engine, explorer snapshot/click paths), `:app` (session, driver, MainActivity deep-link, list banner, strings, tests). Release E2E stays deterministic. No merge of this PR by the agent.
