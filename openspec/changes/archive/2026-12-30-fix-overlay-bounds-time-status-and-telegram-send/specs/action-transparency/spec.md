## ADDED Requirements

### Requirement: Overlay geometry never throws on empty coerce ranges
`ActionOverlayGeometry` pill / corner helpers and `HighlightView` initialization MUST tolerate pre-layout or tiny sizes (`width`/`height` ≤ 0, or `screenW - sideMargins < minPillWidth`). Calls that previously used `coerceIn(min, max)` with `max < min` (e.g. `maximum -155.0` vs `minimum 26.0` on HyperOS density) MUST use a safe range (`safeMax = maxOf(min, max)` or an early default layout) and MUST NOT throw `IllegalArgumentException`.

#### Scenario: Pre-layout HighlightView constructs
- **WHEN** `HighlightView` is constructed before the overlay window has a real size (or with `width=0` / `height=0`)
- **THEN** construction completes without throwing and attach may proceed

#### Scenario: Small or inverted pill width range
- **WHEN** `layoutPill` receives `screenW` so small that the computed max width is below the min edge
- **THEN** it returns a finite safe `PillLayout` without throwing

### Requirement: RUNNING run shows perimeter and status pill
When Accessibility is connected and a run enters `RUNNING`, the action overlay MUST attach and show the emerald perimeter glow plus the bottom status pill (e.g. «Выполняю…»). A geometry failure MUST be fixed at the source — wrapping create in `runCatching` alone is not sufficient product behavior.

#### Scenario: First RUNNING step shows chrome
- **WHEN** diagnostics would previously log `HighlightView create failed: IllegalArgumentException: Cannot coerce value to an empty range` and `show skipped — view not attached`
- **THEN** after the fix, attach succeeds and the overlay is visible for the RUNNING state
