# Proposal: extend-self-check-defaults-and-local-models

## Why
On-Device Self-Check («Режим проверки») already probes permissions, overlay, CRUD, plan, voice STT/TTS resolution, LLM *config*, and safe navigation. Users still need:

1. A **default-apps preflight** before Run — confirm Vox default-app categories are assigned and packages are installed, with a clear path to Settings → Default apps.
2. **Real smoke verification** of downloaded on-device LLM (MediaPipe) and downloaded local/offline STT model files — not just “downloaded=1” in the LLM config note.

## What Changes
1. **Default apps preflight + suite step**
   - On Self-Check screen open (and before Run): evaluate all `DefaultAppCategory` entries (assigned via store/soft-default **and** package installed).
   - Compact preflight banner lists missing/uninstalled category **slugs** with action «Назначить приложения» / «Configure default apps» → `default_apps`.
   - Run remains allowed; suite includes early **`Default apps`** check: `assigned=<N>/<total> missing=[…] uninstalled=[…]` → `PASS` / `WARN` (PII-free slugs only).
2. **On-device LLM smoke check**
   - New suite step (or split from LLM stack): if `downloaded == 0` → `SKIP reason=not_downloaded`; else verify non-empty model file and run lightweight timed smoke inference (`Reply with OK` / short RU prompt, small `maxTokens`, ~15–20s timeout) on a background dispatcher inside `runCatching` — never block UI, never crash runner; report `PASS` with `model`/`engine`/`latencyMs`/`responseLen` or `FAIL` with redacted error class (never raw prompt/response text).
3. **Local STT readiness check**
   - New suite step: if no downloadable STT model file is present → `SKIP reason=not_downloaded` (system RecognitionService check in Voice stays intact); if downloaded → validate files and perform init/readiness smoke **without** opening the microphone; always release in `finally`; `PASS` / `WARN` (runtime not packaged) / `FAIL` with redacted error.
4. RU/EN strings, TalkBack announcements, forest-green compact UI; `SelfCheckRedactor` continues to scrub exports.

## Impact
- Capabilities: `self-check` (modify), `diagnostics` (modify), `default-apps` (modify note), `on-device-llm` (modify), `stt-tts` (modify), `i18n`, `compact-list-ui`
- Risk: on-device LLM smoke may be slow/OOM on weak devices — hard timeout + cancel; never unload a shared engine the user already loaded unless we created a throwaway probe path carefully.
- Out of scope: merging this PR; changing Android system default-app APIs; shipping sherpa-onnx JNI.
