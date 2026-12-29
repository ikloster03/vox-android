# Design: TinyASR on-device STT

## Native packaging

| Choice | Detail |
|--------|--------|
| ABI | `arm64-v8a` only (app already filters to this; Xiaomi 17) |
| Artifact | Prebuilt `core-audio-stt/src/main/jniLibs/arm64-v8a/libvox_tinyasr.so` |
| Rebuild | `scripts/build-tinyasr-ndk.sh` clones pinned TinyASR, `cargo build --release --features c-api --target aarch64-linux-android`, links thin JNI with NDK clang |
| Pins | TinyASR git SHA + `native/tinyasr/rust-toolchain.toml` |
| CI | Packages committed `.so`; optional cache key on pin file if CI later builds native |

Fallback: `System.loadLibrary` failure → `TinyAsrNative.isAvailable() == false` → resolver keeps/falls back to `android-speech-recognizer`.

## Model layout

```
filesDir/models/tinyasr-en-ru-uk/
  en-ru-uk.tzf          # gunzipped from HF en-ru-uk.tzf.gz (~33.4 MiB gz)
  silero_vad.onnx       # gunzipped companion (~1.9 MiB gz)
```

Integrity: SHA-256 of gzip blobs (HF LFS oid) before decompress. `isDownloaded` requires both files non-empty.

## Engine flow

1. Load models once (cached) via `tinyasr_load_file` or memory load after mmap/read.
2. `tinyasr_session_new(lang)` — `ru` or `en` from effective app locale (model also has `uk`).
3. AudioRecord VOICE_RECOGNITION, 16 kHz, mono PCM16 → float [-1,1], push ~100 ms chunks.
4. Parse JSON events: `partial` → `onPartialResult`; `commit` append; `eou` with `p>0.5` → finish session → `onFinalResult`.
5. Optional second pass: `tinyasr_session_finish` already triggers full-context events; use that for final text.
6. `stopListening` / `destroy`: invalidate session gen, stop/release AudioRecord, free session, abandon focus.

## Selection

- Prefs `active_stt_model` = `android-speech-recognizer` | `tinyasr-en-ru-uk`
- Selectable only if `TinyAsrNative.isAvailable()` and model files present
- Missing lib/model → rewrite prefs to system STT + log reason

## Self-Check

No mic: load model, `session_new`, push ~0.5 s silence (or low tone), `finish`, assert no error / returns JSON (empty commits OK). Timing in `initMs`.
