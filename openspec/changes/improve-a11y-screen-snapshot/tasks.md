# Tasks

## 1. Live accessibility tree subscription

- [ ] 1.1 Audit `VoxAccessibilityService` event filters and confirm `TYPE_WINDOW_CONTENT_CHANGED` + `TYPE_WINDOW_STATE_CHANGED` remain enabled in the service info / manifest config; fix any gap so content changes from non-Vox packages schedule distill — verify by code review of service config and a unit/instrumentation-free test hook or log assertion that content-change paths call schedule distill
- [ ] 1.2 Ensure scheduled distill updates the maintained snapshot used by `read_screen` (and does not let own-package overlay events overwrite it) — verify with focused tests or a deterministic fake-event harness that overlay events leave the prior target snapshot intact while foreign content-change events refresh it
- [ ] 1.3 Reduce `read_screen` dependence on fixed paint pauses once live updates work (shorten or gate `ScreenSnapshotWaiter` usage) — verify existing `ScreenSnapshotWaiterTest` still passes and document the new timeout/policy in code comments

## 2. Window picker and last-good application root cache

- [ ] 2.1 Extract window selection into `AccessibilityWindowPicker` (type priority, layer ranking, skip `ru.vox.assistant` / service package, skip empty trees) and wire it from `VoxAccessibilityService` — verify production path still returns a non-Vox application root when both overlay and app windows are present (via unit tests in 3.x)
- [ ] 2.2 Implement last-successful `TYPE_APPLICATION` root cache with invalidation on active package/window identity change, service teardown, and successful selection of a different app window — verify cache hit/miss/invalidation behaviors in picker unit tests
- [ ] 2.3 Define cache identity keys and re-resolve rules so clicks do not use a stale foreign-app root — verify with a unit test that switching from stand A to stand B drops A's cache before reading B

## 3. Unit tests for `AccessibilityWindowPicker`

- [ ] 3.1 Add mocked `AccessibilityWindowInfo` (or descriptor) fixtures covering layered windows, mixed types, Vox overlay package, and empty roots — verify the test module compiles under `./gradlew :feature-a11y:testDebugUnitTest`
- [ ] 3.2 Cover layer ranking, `TYPE_APPLICATION` preference, own-package skip, and empty-tree skip — verify each case has an assertion in `AccessibilityWindowPickerTest`
- [ ] 3.3 Cover cache hit on transient empty scan and invalidation on package/window change — verify failing assertions would catch regressions in cache policy

## 4. Stand harness farm and Release E2E smoke

- [ ] 4.1 Add stand harness #1: static non-empty accessibility tree presented under a translucent overlay window (fixture module or shared fake-window descriptor with a dedicated package) — verify the fixture exposes a stable package id distinct from `ru.vox.assistant`
- [ ] 4.2 Add stand harness #2: dynamically updating content (initial empty/loading → populated nodes) driven without `Thread.sleep` races — verify the harness can advance content via an explicit test signal
- [ ] 4.3 Extend `ru.vox.assistant.releasee2e` / `releaseE2eSmokeTest` so `read_screen` returns non-zero nodes for both stands with the expected packages — verify `./gradlew releaseE2eSmokeTest` passes at least twice locally
- [ ] 4.4 Confirm the Release E2E path stays anti-flap (no emulator, mocked LLM/network where applicable, no sleep races) and that release workflow still invokes `releaseE2eSmokeTest` — verify by inspecting `.github/workflows/release.yml` and re-running smoke twice

## Workflow follow-up

- Archive `improve-a11y-screen-snapshot` after merge and fold `a11y-screen-snapshot` into `openspec/specs/` + `openspec/project.md` capability list.
