# Design

## Context

See `proposal.md` — Why. Today `VoxAccessibilityService` already listens for `TYPE_WINDOW_CONTENT_CHANGED` / `TYPE_WINDOW_STATE_CHANGED` and debounces distillation into `lastDistilledJson`, while `preferredRoot()` ranks windows by type and skips `ru.vox.assistant`. `read_screen` still polls via `ScreenSnapshotWaiter` (up to ~4s) because roots can be briefly null/empty under the overlay and dynamic UIs publish nodes late. Window selection logic lives inside the service and is not unit-tested with mocked `AccessibilityWindowInfo`. Release E2E smoke (`releaseE2eSmokeTest`) is a JVM suite by design: no emulators, no sleep races.

## Goals / Non-Goals

**Goals:**
- Make the maintained snapshot the primary source for `read_screen` on dynamic screens.
- Extract a pure, testable window-selection + cache policy (`AccessibilityWindowPicker`).
- Prove selection/cache with mocked windows; prove `read_screen` contracts with two stand harnesses inside the anti-flap Release E2E gate.

**Non-Goals:**
- Replacing TalkBack or changing semantic click / Telegram send planners.
- Requiring an emulator or physical device for `releaseE2eSmokeTest`.
- Broad refactor of `ScreenDistiller` node schema.
- Guaranteeing zero polling forever on every OEM; only removing paint-pause dependence for the stand/dynamic cases covered by the specs.

## Decisions

### 1. Extract `AccessibilityWindowPicker` as a pure policy object
- **Choice:** Move ranking (`TYPE_APPLICATION` first), package skip (`ru.vox.assistant` / service package), empty-tree skip, and layer ordering into a Kotlin class that accepts window descriptors (or mocked `AccessibilityWindowInfo` via a thin adapter), not the `AccessibilityService` itself.
- **Why:** Matches project convention («pure Kotlin policy objects for testable behavior») and enables JVM unit tests without Robolectric for most cases.
- **Alternatives:** Keep logic private on the service (hard to mock windows); use only Robolectric (heavier, more flaky).

### 2. Last-good `TYPE_APPLICATION` root cache with explicit invalidation
- **Choice:** Cache identity keys such as `(packageName, windowId)` (and optionally layer) together with a way to re-resolve root (or a distilled snapshot fallback). Invalidate on `TYPE_WINDOW_STATE_CHANGED` when package/window id differs, on service disconnect, and when a successful scan selects a different application window.
- **Why:** Transient empty `windows` / null `root` under overlay currently causes false `[]` or forces waiter polling.
- **Alternatives:** Always rescan (status quo); cache only distilled JSON without re-bind (risks stale click targets — prefer caching selection identity and refreshing distill from a resolved root when possible).

### 3. Live subscription remains event-driven; shorten waiter role
- **Choice:** Keep debounce on content/state events; treat `ScreenSnapshotWaiter` as a short safety net or remove/reduce timeout once stands prove live updates. Own-package events continue to be ignored so the overlay never overwrites the target snapshot.
- **Why:** Spec requires independence from fixed paint pauses, not necessarily deleting every poll.
- **Alternatives:** Synchronous distill on every event (jank); only poll on `read_screen` (misses continuous updates).

### 4. Stand harness farm without breaking anti-flap smoke
- **Choice:** Add two fixture modules/apps (or shared fixture descriptors):
  1. **Static stand** — stable non-empty tree, exercised «under» a translucent overlay window in the fake window list.
  2. **Dynamic stand** — initially empty/loading, then publishes nodes (Weather/Telegram-like), driven by an in-test content-change signal rather than wall-clock sleep.
- Wire those trees into `releaseE2eSmokeTest` through the same picker + snapshot path used in production (injected fakes / fake service façade). Ship the stand app sources in-repo so instrumented tests can reuse them later, but **do not** gate Release APK on an emulator.
- **Why:** Project rules require deterministic Release E2E without emulators; the user still wants a CI «farm» of two stands and non-zero `read_screen` assertions with expected packages.
- **Alternatives:** Emulator instrumented-only gate (conflicts with anti-flap); pure string JSON fixtures without window picker (would not cover cache/layer bugs).

### 5. Package naming for stands
- **Choice:** Reserve dedicated test packages (e.g. `ru.vox.stand.staticoverlay`, `ru.vox.stand.dynamic`) distinct from `ru.vox.assistant`, and assert those package names appear in distilled/`read_screen` output metadata or node provenance used by smoke tests.
- **Why:** Clear expectations in Release E2E; avoids colliding with production package skip rules.

## Risks / Trade-offs

- **[Stale cache clicks]** → Mitigation: invalidate on window/package identity change; prefer re-resolving root before click; never use another app's cache.
- **[OEM layer/type quirks]** → Mitigation: keep type priority + layer sort; unit-test edge orderings; stands encode the overlay-under-app case.
- **[Debounce lag]** → Mitigation: keep debounce short (current ~300ms order); document that `read_screen` may still briefly see previous frame, not empty.
- **[Harness drift from real Telegram/Weather]** → Mitigation: stands model empty→populated and overlay stacking only; real-app flakes stay out of the anti-flap gate.
- **[Scope creep into instrumented CI]** → Mitigation: optional instrumented job later; Release smoke stays JVM.

## Migration Plan

1. Land picker + cache behind existing service API (`currentScreenJson` / `lastDistilledJson`) with no tool schema changes.
2. Add unit tests and stand harnesses; extend `releaseE2eSmokeTest`.
3. Tighten or remove paint-heavy waiter defaults only after smoke proves non-empty reads on both stands.
4. Rollback: revert picker wiring and restore previous `preferredRoot()`; smoke tests that depend on stands would be removed with the change.

## Open Questions

- Exact distilled JSON field used to assert stand package in smoke (top-level package metadata vs per-node) — decide during implementation without changing the requirement that the expected stand package is observable.
