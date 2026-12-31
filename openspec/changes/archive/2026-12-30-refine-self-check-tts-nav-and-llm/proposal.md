# Change: Refine Self-Check TTS, safe-nav target, and LLM engine reporting

## Why

Live on-device Self-Check on Vox **0.23.0 (2300)** (Xiaomi 17 / Android 16 / HyperOS) produced three incorrect results:

1. **Voice STT/TTS** reported `tts=fail` after a ~3000ms timeout even though the live `AgentSession` TTS had already initialized (`TTS setLanguage=ru_RU result=1`). A competing cold `TextToSpeech` on a non-Main thread with a tight latch caused a false WARN.
2. **Safe nav & screen read** reported `PASS` with `targetPkg=com.android.systemui` after only ~13ms settle, then blindly pressed `global_back` ×3 and left the Self-Check screen. SystemUI was treated as a settled target app.
3. **LLM stack** reported `engine=none` despite `onDeviceMode=HYBRID_FALLBACK` and `downloaded=1`, because Self-Check only read the lazily loaded shared engine instance, unlike Diagnostics which falls back to the configured MediaPipe engine id and active model slug.

## What Changes

- Prefer the live session TTS readiness (`source=session`) before constructing a second `TextToSpeech`; cold probe runs on `Dispatchers.Main` with a ~5s timeout and always `shutdown()` on Main in `finally`.
- Ignore SystemUI / own package / IME / OEM overlay plugins when waiting for the launched safe target; require a real application package with `nodes > 0`; WARN if only SystemUI/own package is seen; return to Vox without blind Back storms inside `ru.vox.assistant`.
- Report configured on-device engine id (`mediapipe-tasks-genai`) and active model slug consistently with `VoxDiagnostics`, even before lazy engine load.
- Add unit tests covering all three refinements.

## Impact

- Affected specs: `self-check` (new capability delta), `diagnostics` (reporting consistency)
- Affected code: `AndroidSelfCheckDeps`, `SelfCheckDeps` / runner notes, `AgentSessionController` (expose TTS ready), pure policy helpers + unit tests
- No destructive device actions; Release E2E smoke must stay green
- Does **not** change product TTS/STT runtime behavior outside Self-Check probing
