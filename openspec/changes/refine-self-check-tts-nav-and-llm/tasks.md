# Tasks: refine-self-check-tts-nav-and-llm

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas (`self-check`, `diagnostics`)
- [x] `openspec validate refine-self-check-tts-nav-and-llm --strict`

## 2. TTS probe refinement
- [x] Expose live session TTS readiness from `AgentSessionController`
- [x] Prefer session-ready TTS (`tts=ok source=session`) without a second engine
- [x] Cold-start TTS on Main with ~5s timeout; always `shutdown()` on Main in `finally`
- [x] Unit tests: session path + Main/timeout policy

## 3. Safe-nav settle + return
- [x] Pure ignore policy for SystemUI / own / IME / OEM plugins
- [x] Wait up to ~2.5–3s for launched target (or real non-systemui `TYPE_APPLICATION`) with `nodes > 0`
- [x] WARN (not PASS) when only SystemUI/own package is seen
- [x] Return to Vox via reorder/single-top; at most 1 Back while not in Vox; never Back inside `ru.vox.assistant`
- [x] Unit tests for ignore/settle/return policy + runner WARN on systemui metrics

## 4. LLM engine reporting
- [x] Report configured engine id + active model slug like Diagnostics (even before lazy load)
- [x] Unit test: engine/model present with `downloaded=1` and null shared engine

## 5. Verification
- [x] `openspec validate refine-self-check-tts-nav-and-llm --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
