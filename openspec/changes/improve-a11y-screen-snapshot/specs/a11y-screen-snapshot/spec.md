# Spec Delta

## Purpose

Defines how Vox keeps a TalkBack-safe accessibility snapshot of the app under the assistant overlay, selects the correct application window for `read_screen`, and proves that behavior with deterministic stand harnesses in Release E2E smoke.

## ADDED Requirements

### Requirement: Live Tree Subscription For Screen Snapshots
The accessibility service SHALL subscribe to window content and window state change events and update the maintained screen snapshot from those events, so `read_screen` does not depend on a fixed paint pause after navigation.

#### Scenario: Content change refreshes snapshot
- **WHEN** a non-Vox package emits `TYPE_WINDOW_CONTENT_CHANGED` (or `TYPE_WINDOW_STATE_CHANGED`)
- **THEN** the service schedules a distilled snapshot update of the preferred application window

#### Scenario: Own overlay events do not overwrite target snapshot
- **WHEN** an accessibility event originates from the Vox overlay package (`ru.vox.assistant`)
- **THEN** the maintained target-app snapshot is left unchanged

#### Scenario: Dynamic screens readable without paint pause
- **WHEN** the foreground app publishes nodes asynchronously (e.g. Weather load or Telegram «Избранное»)
- **THEN** a subsequent `read_screen` can observe a non-empty snapshot driven by content-change updates rather than a hard-coded draw delay

### Requirement: Prefer Application Window Under Overlay
When multiple accessibility windows are present, window selection for snapshots and `read_screen` SHALL prefer `TYPE_APPLICATION` windows, skip the Vox package, skip empty trees, and rank remaining candidates by window layer so the app under the overlay is chosen.

#### Scenario: Overlay skipped in favor of application window
- **WHEN** windows include a Vox overlay and a `TYPE_APPLICATION` window with a non-empty tree
- **THEN** selection returns the application window root, not the Vox package

#### Scenario: Empty trees are skipped
- **WHEN** a higher-ranked candidate window has an empty accessibility tree
- **THEN** selection continues to the next eligible non-empty `TYPE_APPLICATION` window

#### Scenario: Layer ranking among application windows
- **WHEN** several eligible `TYPE_APPLICATION` windows exist
- **THEN** the window with the higher accessibility layer is preferred

### Requirement: Cache Last Successful Application Root
The system SHALL cache the last successful `TYPE_APPLICATION` root used under the overlay and reuse it when a transient empty scan would otherwise yield a false empty snapshot. The cache MUST be invalidated when the active application or target window identity changes.

#### Scenario: Cache hit during transient empty scan
- **WHEN** a momentary scan finds no usable root but a cached application root for the same active app/window is still valid
- **THEN** snapshotting uses the cached root instead of returning an empty tree

#### Scenario: Cache invalidated on app or window change
- **WHEN** the active application package or target window identity changes
- **THEN** the previous cached root is discarded before selecting a new window

#### Scenario: No stale cache across unrelated apps
- **WHEN** the user switches from app A to app B
- **THEN** `read_screen` does not return nodes from app A's cached root

### Requirement: Window Picker Unit Coverage
Window selection and cache policy SHALL be covered by unit tests that mock accessibility window objects and assert layer ranking, `TYPE_APPLICATION` preference, Vox package skip, empty-tree skip, and cache hit/miss/invalidation behavior.

#### Scenario: Mocked windows exercise picker policy
- **WHEN** the window-picker unit suite runs with mocked window objects
- **THEN** cases for layer order, type filter, own-package skip, empty trees, and cache invalidation all pass without a device or emulator

### Requirement: Stand Harness Farm In Release E2E
CI SHALL provide two deterministic stand harnesses—one with a static accessibility tree under a translucent overlay, and one with dynamically updating content—and `releaseE2eSmokeTest` SHALL assert that `read_screen` returns non-zero nodes associated with the expected stand packages without flaps, network, or emulators.

#### Scenario: Static overlay stand yields non-empty read_screen
- **WHEN** Release E2E smoke exercises the static stand harness (tree under a translucent overlay)
- **THEN** `read_screen` returns a non-empty node set tagged with that stand's package

#### Scenario: Dynamic stand yields non-empty read_screen after content updates
- **WHEN** Release E2E smoke exercises the dynamic stand harness (content updates after an initial empty or loading state)
- **THEN** `read_screen` returns a non-empty node set tagged with that stand's package without relying on `Thread.sleep` races

#### Scenario: Anti-flap constraints preserved
- **WHEN** `releaseE2eSmokeTest` runs in CI
- **THEN** the suite remains deterministic (mocked LLM/network where applicable, no emulator dependency, no sleep-based races)
