# Proposal: Secure Vision Fallback (PR #2)

## Why

Some apps (Yandex Lavka, Canvas/WebView/Flutter UIs) expose an empty or sparse accessibility tree, so `read_screen` alone cannot drive reliable UI automation. The agent needs an opt-in, privacy-safe screenshot → multimodal LLM path that returns compact text (labels + approximate tap coordinates) without ever persisting image bytes. Banking, password, lockscreen, and `FLAG_SECURE` surfaces must be hard-blocked.

## What Changes

1. **RAM-only screenshot capture** (`feature-a11y`) via `AccessibilityService.takeScreenshot` (minSdk 31; no MediaProjection dialog). HardwareBuffer → ARGB_8888 → longest side ≤1024 → JPEG ~70–75% → Base64 in memory only; always close/recycle; never write image/Base64 to disk, prefs, Room, ChatMemory, ActionMemory, or logs.
2. **`VisionSecurityGuard`** — refuse before capture when: vision toggle OFF (default), password/sensitive autofill nodes present, denylisted banking/payment/password-manager/2FA packages or keyguard/systemui windows, or per-turn vision call cap (≥3) exceeded. Map `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW` (and other takeScreenshot errors) to localized structured codes without crashing.
3. **Vision LLM client** (`core-llm`) — OpenAI-compatible multimodal chat completions (`text` + `image_url` data-URL, `detail: low`). Settings: opt-in toggle + optional dedicated vision endpoint/model/encrypted API key; blank fields fall back to main LLM config. Clear RU/EN copy when a text-only model returns 400/422.
4. **Tool `analyze_screen_vision(question)`** (`core-agent`) — security guard → capture → vision LLM → **text-only** analysis into the ReAct history (never Base64). Fallback-only: sparse/empty `read_screen`, `StallDetector` stall recovery, or explicit user visual ask. Prompts: always `read_screen` first; act on coordinates via `ui_action` tap `(x,y)`; never TTS-read all screen nodes unless the user asked.

## Capabilities

- `agent-tools` (modify) — `analyze_screen_vision`, fallback gating, coordinate tap, prompts
- `secure-vision` (add) — capture, security guard, RAM-only contract, settings, vision LLM

## Impact

`:feature-a11y` (capture + guard + `canTakeScreenshot`), `:core-llm` (multimodal vision request), `:core-agent` (tool, policy, prompts, stall hint), `:app` (settings prefs/UI, AssistRuntime wiring, strings). Release E2E stays mocked/deterministic. App Explorer mode remains out of scope (PR #3).
