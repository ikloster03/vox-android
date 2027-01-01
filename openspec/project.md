# Vox — project context (OpenSpec)

## Purpose

Vox is a Russian-first **voice accessibility assistant for Android** that works **alongside TalkBack** (not instead of it). It listens, runs a ReAct agent loop over an LLM, speaks replies via TTS, and drives the device through Accessibility semantic actions plus safe tool calls.

Target: Android 12+ (`minSdk 31`, `targetSdk 35`), ABI `arm64-v8a`.

## Module map

| Module | Role |
|--------|------|
| `:app` | Compose UI (setup, LLM settings, models, chat, command test), overlay session, device bridges (contacts, notes, weather, app launch); also hosts Plan file store and several data packages |
| `:core-data` | Local SQLite notes/tasks/scenarios stores, goal timestamp verifier helpers |
| `:core-debug` | Ring buffer `VoxDebugLog`, secret redaction, diagnostic export |
| `:core-llm` | `LlmProvider`, OpenAI-compatible HTTP client, local stub, `FallbackLlmRouter` |
| `:core-agent` | `AgentOrchestrator`, tool registry, confirmation guard, anti-hallucination heuristics, weather parsers/formatters |
| `:core-audio-stt` | `SttEngine`, AudioFocus, SpeechRecognizer + RecognitionService ranking/retry, Sherpa-ONNX scaffold |
| `:feature-voice-assistant` | Digital Assistant (`VoiceInteractionService` / session / recognition stub) |
| `:feature-a11y` | `VoxAccessibilityService`, `ScreenDistiller`, Telegram adapter, semantic click (+ parent / `dispatchGesture` fallback) |

Architecture decisions (CURRENT vs TARGET graphs, ADRs, fitness-check names):
[`docs/architecture/`](../docs/architecture/README.md). OpenSpec change in flight:
`openspec/changes/define-architecture-decisions/`.

## Stack

- Kotlin, Jetpack Compose, Coroutines, kotlinx.serialization, OkHttp
- Accessibility Service (semantic `ACTION_CLICK` / `SET_TEXT` / `SCROLL`, gesture tap fallback)
- STT: Android `SpeechRecognizer` with external RecognitionService preference (Google Speech Services > Search > AiAi)
- TTS: Android `TextToSpeech` with post-`onDone` auto-listen policy
- LLM: DeepSeek / custom OpenAI-compatible / local stub; EncryptedSharedPreferences for API keys

## Critical product rules

1. **Sensitive tools** (destructive deletes like `forget_fact`, payments, …) require explicit voice/button confirmation via `ConfirmationGuard`. Never claim «отправлено» without a real successful tool result.
2. **Safe tools** (`call_contact`, `create_note`, `get_weather`, `get_current_time`, `open_app`, `send_telegram_message` when channel is explicit, …) execute without confirmation. If the user asks to send a message without naming Telegram/SMS/email, ask which channel — unless a Vox default app is set for that category (then use it immediately). Explicit app/channel naming always overrides the Vox default.
3. **Anti-hallucination**: strip `[tools_used: …]` / `[past_action_completed …]` from history, UI, and TTS; corrective retry when the model narrates device actions with `tools=[]`.
4. **Voice / mic lifecycle**: STT listens only while the overlay is open for voice input (or Chat mic is explicitly pressed). After a final task reply, do **not** auto-start STT; confirmation prompts may auto-listen once. On dismiss/hide/stop/submit, stop+release STT immediately and drop late callbacks. Quiet `NO_MATCH` / speech-timeout must not error-loop or capture TTS echo.
5. **STT resilience**: prefer Google Speech Services over AiAi; rotate services on `ERROR_NO_MATCH`; hard-reset + retry on `ERROR_RECOGNIZER_BUSY` / `ERROR_SERVER_DISCONNECTED`.
6. **UI click reliability**: `ACTION_CLICK` → clickable parent walk → `dispatchGesture` center tap.

## Conventions

- Spec-driven changes via OpenSpec (`openspec/`) — see `openspec/AGENTS.md` and root `AGENTS.md`.
- Conventional Commits (`feat`, `fix`, `refactor`, `perf`, `test`, `docs`, `chore`, `ci`, `build`, `style`, `revert`).
- Prefer pure Kotlin policy objects for testable behavior; keep Android framework I/O at the edges.
- Release APK signing via GitHub Secrets `VOX_KEYSTORE_*`; do not break that contract.
- Anti-flap Release E2E smoke suite must stay deterministic (mocked LLM/network, no `Thread.sleep` races, no emulators).

## Spec capabilities (baseline)

- `voice-overlay` — assistant overlay, session lifecycle, TTS → auto-STT
- `stt-tts` — recognition service ranking, retries, TTS completion policy
- `agent-tools` — ReAct loop, confirmation, hallucination guards
- `telegram-automation` — send / call via Telegram + a11y click paths
- `weather-notes` — `get_weather` / `create_note` safe tools
- `architecture-governance` — reviewable ADRs / decision index (delta under `changes/define-architecture-decisions/`; archive after merge)
