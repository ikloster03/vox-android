# Tasks: add-secure-vision-fallback (PR #2)

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `agent-tools` + `secure-vision`
- [x] `openspec validate add-secure-vision-fallback --strict`

## 2. Screenshot capture (feature-a11y)
- [x] `canTakeScreenshot=true` in accessibility service XML
- [x] RAM-only capture: takeScreenshot → HardwareBuffer → ARGB_8888 → ≤1024px → JPEG ~70–75% → Base64; close/recycle in finally
- [x] Never persist image/Base64; metadata-only logs
- [x] Unit tests for downscale/compress sizing helper

## 3. VisionSecurityGuard
- [x] Opt-in default OFF; password nodes / sensitive autofill; package denylist; systemui/keyguard
- [x] Map `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW` (+ other codes) to structured localized errors
- [x] Per-turn cap ≤3 vision calls
- [x] Unit tests for each refusal path

## 4. Vision LLM + Settings
- [x] Multimodal OpenAI-compatible vision client (`text` + `image_url` data URL, detail=low)
- [x] Graceful text-only model 400/422 → localized “configure vision model”
- [x] SecureSettingsStore: `visionFallbackEnabled` (default false) + optional vision endpoint/model/encrypted API key
- [x] LlmSettingsScreen Vision section (RU/EN strings, MaterialTheme)
- [x] Unit tests for request formatting / error mapping / prefs

## 5. Agent tool + fallback gating
- [x] `analyze_screen_vision(question)` tool; text-only tool result; no Base64 in history/logs
- [x] Fallback gate: sparse/empty read_screen OR stall OR explicit visual ask
- [x] `ui_action` coordinate tap `(x,y)` for vision-derived points
- [x] RU/EN system prompts: read_screen first; vision fallback-only; no TTS dump of all nodes
- [x] Stall recovery hint toward vision when enabled
- [x] Unit tests for gating, history hygiene, stall hint

## 6. Verification
- [x] `openspec validate add-secure-vision-fallback --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
