# Tasks: add-tinyasr-stt-engine

## 1. OpenSpec
- [x] proposal.md / tasks.md / design.md / deltas (`stt-tts`, `diagnostics`, `i18n`, `compact-list-ui`)
- [x] `openspec validate add-tinyasr-stt-engine --strict`

## 2. Native TinyASR + JNI
- [x] Pin TinyASR commit; `scripts/build-tinyasr-ndk.sh` → `libvox_tinyasr.so` (arm64-v8a)
- [x] JNI wrapper over C API (load / session / push / finish / free); safe null handling
- [x] `TinyAsrNative` Kotlin loader with `isAvailable()`; never crash on `UnsatisfiedLinkError`
- [x] Package under `core-audio-stt` jniLibs; document rebuild in script README comments

## 3. Model download + catalog
- [x] Catalog id `tinyasr-en-ru-uk` (HF `en-ru-uk.tzf.gz` + VAD companion); SHA-256 / size verify; gunzip to files dir
- [x] Models UI: selectable when lib+model ready; download/cancel/delete; RU/EN strings
- [x] `SttEngineResolver` treats TinyASR as selectable when runtime + model present; else fallback to system STT

## 4. Engine + mic lifecycle
- [x] `TinyAsrSttEngine` implements `SttEngine` (AudioRecord 16 kHz mono, focus, partials/final/EOU)
- [x] `AssistRuntime.createStt` wires TinyASR or Android STT; `SwitchingSttEngine`; CommandTest stops on background/typing
- [x] Session generation: stop/destroy releases AudioRecord + native session; late callbacks dropped; no auto-restart after TTS/task

## 5. Diagnostics + Self-Check
- [x] Diagnostics header `STT: tinyasr (model=en-ru-uk, loaded=yes|no)` + downloaded STT count
- [x] Self-Check Local STT: SKIP / PASS / FAIL for TinyASR without microphone; release in `finally`
- [x] README + NOTICE attribution (GPL-3.0-or-later)

## 6. Tests + gates
- [x] Unit tests: resolver/fallback; download/cancel/delete/integrity; mic release; Self-Check paths; diagnostics line
- [x] `openspec validate --strict`; `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2 (no real model required)
