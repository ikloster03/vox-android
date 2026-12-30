# Design: action transparency + Plan

## Decisions

1. **Overlay in `:feature-a11y` as a custom `View`** — no Compose in a11y module; `WindowManager` + `TYPE_ACCESSIBILITY_OVERLAY` from the service; tear down in `onUnbind`/`onDestroy`.
2. **TalkBack invisibility** — root `IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS`, not focusable/clickable; flags `NOT_TOUCHABLE|NOT_FOCUSABLE|NOT_TOUCH_MODAL|LAYOUT_IN_SCREEN`; package stays `ru.vox.assistant` so picker already skips it.
3. **Own-action window** — `VoxActionMarker` (monotonic deadline) set before click/setText/gesture/global/openApp; user intervention only if event outside that window and not system/own package.
4. **`ActionExecutionTracker` in `:core-agent`** — pure Kotlin state machine (`IDLE`/`RUNNING`/`PAUSED`/`COMPLETED`/`FAILED`); callbacks for overlay + speech + plan persistence injected from `:app`.
5. **Plan persistence like `ChatMemoryStore`** — JSON under `filesDir/plan_tasks.json`, `ReentrantLock`, `StateFlow`; no Room/DataStore.
6. **Pause cooperatively** — tracker exposes `isPaused` / `throwIfPaused`; agent job cancel on auto-pause; resume creates a new turn from saved instruction + lastCompletedStep context.
7. **Step TTS** — short non-final utterances via existing TTS with barge-in; dedupe identical consecutive phrases; never speak `pkg=` / coords / node ids (`ActionStepSpeechFormatter`).
8. **Nav** — third root tab «План»; widen pill `widthIn(max≈360.dp)`; badge count = active + paused tasks.
