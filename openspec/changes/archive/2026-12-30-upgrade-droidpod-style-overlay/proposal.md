# Proposal: upgrade DroidPod-style action overlay

## Why

Текущий `ActionHighlightOverlay` рисует статичную синюю px-рамку и верхний chip — визуально устарел и плохо читается на OEM с настоящими rounded corners / cutout (HyperOS, Android 16). Нужен perimeter glow в стиле DroidPod `AgentOverlay` (анимированный shimmer по физическому краю + нижняя status pill), строго в emerald-палитре Vox, с сохранением всех TalkBack / pause / HyperOS гарантий и без загрязнения vision-скриншотов.

## What Changes

1. **Window policy** — `TYPE_ACCESSIBILITY_OVERLAY` через service context; 5 flags; `windowAnimations = 0`; cutout `ALWAYS` (API 30+) / `SHORT_EDGES` (28–29); `fitInsetsTypes = 0`; TalkBack-невидимость; title `VoxActionHighlight` исключается из picker/distiller.
2. **Animated emerald edge glow** — true display corners (API 31+), AGSL RuntimeShader (API 33+) с canvas/`PathMeasure` fallback, clockwise shimmer 15%/3200 ms, action-energy lift, опциональный target highlight `#3DDC97`.
3. **Bottom status pill** — capsule «Vox управляет» / «Vox is controlling» (или step label), dodge от target bounds, fade-in 180 ms; **instant detach** на pause/stop/cancel (`hideHighlightImmediate`).
4. **Vision suppress** — временно скрывать оверлей на время `SecureScreenshotCapturer` / `analyze_screen_vision`, восстанавливать если run ещё `RUNNING`.
5. **Unit tests** — policy flags, geometry/pill dodge, hide + suppress lifecycle.

## Capabilities

- `action-transparency` (MODIFIED) — визуал оверлея, window/TalkBack policy, instant hide, palette
- `secure-vision` (MODIFIED) — suppress overlay during screenshot capture

## Impact

`:feature-a11y` (overlay, window policy, geometry helpers, service capture path, strings); unit-тесты. Release E2E smoke не должен флапать. Не мержить без зелёных `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
