# Design: TinyASR on-device STT

## Native packaging

| Choice | Detail |
|--------|--------|
| ABI | `arm64-v8a` only (app already filters to this; Xiaomi 17), 16 KiB page alignment |
| Artifact | Prebuilt `core-audio-stt/src/main/jniLibs/arm64-v8a/libvox_tinyasr.so` |
| Rebuild | `scripts/build-tinyasr-ndk.sh`: pinned checkout, `cargo rustc --release --features c-api --target aarch64-linux-android --crate-type staticlib`, linked with `native/tinyasr/vox_tinyasr_jni.c` |
| Pins | `native/tinyasr/PINNED_COMMIT`, `rust-toolchain.toml`, `NDK_VERSION` |
| CI | Verifies `native/tinyasr/libvox_tinyasr.so.sha256` and packages the committed library |

JNI is handwritten C over the TinyASR C API. Following Telegram-Android, the Rust part is prebuilt with a pinned toolchain and remapped paths.

Fallback: a failed `System.loadLibrary` or an unexpected API version makes `TinyAsrNative.isAvailable()` false, and the resolver uses `android-speech-recognizer`.

## Model layout

```
filesDir/models/tinyasr-en-ru-uk/
  en-ru-uk.tzf          # gunzipped from en-ru-uk.tzf.gz (31.9 MiB)
  silero_vad.onnx       # gunzipped from silero_vad.onnx.gz (1.8 MiB)
```

The Hugging Face revision is pinned so the fixed size and SHA-256 checks keep working and the pack stays compatible with the pinned library. Both files are verified and unpacked into `.part` files and moved into place together. `isDownloaded` requires both files with their exact sizes.

## Engine flow

1. `AudioRecord` (VOICE_RECOGNITION, 16 kHz mono PCM16) starts with exclusive audio focus; on a cold start the buffer holds speech while the model loads.
2. `TinyAsrModelHolder` caches one model. Deleting it defers `tinyasr_free` until live sessions end.
3. `tinyasr_session_new` with `ru` or `en` from the effective app locale. 80 ms chunks are pushed.
4. Events: `partial` updates live text. `eou` is provisional; the utterance ends on a `commit` with no open words (end-of-turn head or VAD silence).
5. Bounds measured in audio time: 8 s without speech, 6 s without change, 30 s total.
6. `tinyasr_session_finish` applies the full-context pass. The automatic trailing `.`/`!` is removed for local command matching. An empty result maps to the same no-speech errors as system STT.
7. `stopListening` / `destroy` invalidate the run and stop recording synchronously. The worker releases `AudioRecord` and the session in `finally`, before any terminal callback. Callbacks of an invalid run are dropped.

## Selection

- Prefs `active_stt_model` = `android-speech-recognizer` | `tinyasr-en-ru-uk`.
- Missing library or model resets prefs to system STT and logs the reason.
- `SwitchingSttEngine` re-resolves on each start and hands a request to system STT if the model fails to load.

## Self-Check

On a background dispatcher: load the model, open a session, push about one second of a quiet synthetic tone, `finish`. Any error, including a missing library, is `FAIL`. A model loaded only for the probe is unloaded.
