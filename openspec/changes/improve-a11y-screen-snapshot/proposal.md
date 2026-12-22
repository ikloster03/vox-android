# Proposal

## Why

`read_screen` still depends on short paint/poll pauses (`ScreenSnapshotWaiter`) because the accessibility snapshot can lag behind dynamic UIs (Telegram «Избранное», system Weather) and can briefly become empty when the Vox overlay sits above the target app. Strengthening live tree updates, caching the last good application window, and locking the contract with deterministic harnesses will make screen reading reliable without flaky waits.

## What Changes

- Keep (and harden) continuous accessibility-tree refresh on `TYPE_WINDOW_CONTENT_CHANGED` / window-state changes so `read_screen` consumes a maintained snapshot instead of relying on post-`open_app` paint pauses.
- Introduce a pure window-selection policy (extracted as `AccessibilityWindowPicker`) that prefers `TYPE_APPLICATION` under the overlay, skips `ru.vox.assistant`, skips empty trees, and ranks by window `layer`.
- Cache the last successful `TYPE_APPLICATION` root under the overlay, with explicit invalidation when the active app/window identity changes, to avoid rescanning all windows and emitting false empty snapshots during transient gaps.
- Add unit tests for the picker (mocked `AccessibilityWindowInfo`) covering layer ranking, type/package/empty filters, and cache hit/miss/invalidation.
- Add a CI farm of two fixture/harness apps (static tree under a translucent overlay; dynamically updating content) and extend `releaseE2eSmokeTest` so `read_screen` returns non-zero nodes tagged with the expected stand packages without flaps or emulators.

## Capabilities

### New Capabilities

- `a11y-screen-snapshot`: Live accessibility tree snapshotting for `read_screen`, application-window selection under the Vox overlay (including last-good root cache), and deterministic stand-harness coverage in Release E2E smoke.

### Modified Capabilities

- (none)

## Impact

- `:feature-a11y` — `VoxAccessibilityService` event → distill path; extract/use `AccessibilityWindowPicker`; cache invalidation rules.
- `:app` — `read_screen` / `ScreenSnapshotWaiter` may shorten or drop paint-dependent polling once live snapshots are trustworthy.
- New test fixtures/harnesses (two stand apps or equivalent tree fixtures) wired into CI / `releaseE2eSmokeTest`.
- Release gate remains anti-flap: mocked LLM/network, no `Thread.sleep` races, no emulators in the smoke suite.
- After archive: add `a11y-screen-snapshot` to `openspec/project.md` capability list.
