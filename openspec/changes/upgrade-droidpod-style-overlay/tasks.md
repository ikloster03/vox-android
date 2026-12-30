# Tasks: upgrade-droidpod-style-overlay

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `action-transparency`, `secure-vision`
- [x] `openspec validate upgrade-droidpod-style-overlay --strict`

## 2. Window policy + TalkBack / HyperOS safety
- [x] Expand `ActionOverlayWindowPolicy`: 5 flags, `windowAnimations = 0`, cutout ALWAYS (API 30+) / SHORT_EDGES (28–29), `fitInsetsTypes = 0`
- [x] Keep attach via AccessibilityService context; title `VoxActionHighlight`
- [x] TalkBack invisibility flags + `onInitializeAccessibilityNodeInfo`
- [x] Keep own-package / title exclusion in window picker / distiller

## 3. Emerald perimeter glow + status pill
- [x] True corner radii (API 31+ RoundedCorner, fallback 16dp)
- [x] AGSL RuntimeShader edge glow (API 33+) + PathMeasure fallback
- [x] Clockwise shimmer 15% / 3200ms + action-energy lift
- [x] Bottom-center status pill (Forest/Mist/Leaf), dodge target bounds
- [x] Fade-in 180ms; instant detach via `hideHighlightImmediate()` (zero fade-out on pause)
- [x] Optional target element emerald highlight
- [x] Stop animation callbacks on detach/hide
- [x] Localized default label «Vox управляет» / «Vox is controlling»

## 4. Vision screenshot suppression
- [x] Suppress/hide overlay around `captureSecureScreenshotForVision` / `SecureScreenshotCapturer`
- [x] Restore only when run is still RUNNING

## 5. Unit tests
- [x] Window policy: ALWAYS cutout API 30+, animations 0, TalkBack flags
- [x] Pure geometry: shimmer arc-length + pill dodge
- [x] Instant hide on PAUSED / COMPLETED / FAILED + suppress lifecycle

## 6. Verification
- [x] `openspec validate upgrade-droidpod-style-overlay --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
