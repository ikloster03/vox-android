# Proposal: add-tinyasr-stt-engine

## Why

Vox currently relies on Android `SpeechRecognizer` (Google Speech Services) for live STT. Users want a selectable **on-device** engine with strong Russian accuracy and no cloud dependency for recognition. Telegram’s **TinyASR** (`en-ru-uk`, ~32 MiB INT4 pack, FLEURS RU WER 5.1) fits the product: streaming partials, Silero VAD, end-of-turn, punctuation — without bundling the large model in the APK.

## What Changes

1. **Native TinyASR runtime (arm64-v8a)**
   - Thin JNI over TinyASR C API (`tinyasr_load` / `session_push` / `finish`).
   - Ship a **prebuilt** `libvox_tinyasr.so` for `arm64-v8a` only (matches app ABI filter / Xiaomi 17).
   - Documented rebuild script with pinned TinyASR commit + Rust toolchain; CI packages the prebuilt (no Rust cross-compile in every CI job).
   - If the `.so` fails to load → engine unavailable, fall back to `android-speech-recognizer` with a clear log — never crash.

2. **On-demand model pack**
   - Catalog entry `tinyasr-en-ru-uk`: download `en-ru-uk.tzf.gz` (+ companion `silero_vad.onnx.gz`) from Hugging Face, verify size/SHA-256, decompress to app files dir.
   - Reuse Models download UI (progress / cancel / delete / size / Wi-Fi guard). Model **not** bundled in APK.
   - Diagnostics: downloaded STT model count + `STT: tinyasr (model=en-ru-uk, loaded=yes|no)` vs system engine.

3. **Selectable STT engine**
   - Settings/Models: `Системный (Google)` / `TinyASR (на устройстве)` with download row.
   - `TinyAsrSttEngine` implements `SttEngine` (partials, final, end-of-speech/errors) via `AudioRecord` 16 kHz mono PCM + audio focus.
   - Standing mic invariant preserved: listen only while assistant open / entering task; release `AudioRecord` + native session in `finally`; drop late callbacks.

4. **Self-Check Local STT**
   - When TinyASR model is downloaded: load + push short silent/tone PCM (no mic) → `PASS`/`FAIL` with `engine=tinyasr model=en-ru-uk initMs=…`.
   - When not downloaded → `SKIP reason=not_downloaded`.

5. **Attribution**
   - README + `NOTICE` for TinyASR (GPL-3.0-or-later + app-store exception). User informed of license implications.

## Impact

- Capabilities: `stt-tts` (modify), `diagnostics` (modify), `i18n`, `compact-list-ui`
- Risk: native/JNI load failures on unsupported ABI; model download/integrity; mic lifecycle regressions; GPL linking note for distribution.
- Out of scope: multi-ABI builds beyond arm64-v8a; bundling ASR weights in APK; replacing Whisper/GigaAM catalog placeholders; merging this PR.

## Build approach (decision)

**Commit a prebuilt arm64-v8a shared library** produced by `scripts/build-tinyasr-ndk.sh` (pinned TinyASR git SHA + Rust toolchain via `rust-toolchain.toml`).  
**Why not build Rust in every CI job:** current CI has no NDK/Rust Android target; MediaPipe already uses a prebuilt native AAR; keeps unit-test/lint jobs fast and deterministic. Rebuild script + CI cache notes document how to refresh the `.so` when bumping TinyASR.
