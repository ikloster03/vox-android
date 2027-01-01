## Context

Explorer and Scenarios can leave media playing (PiP, miniplayer, background audio, media notifications). Cleanup must apply to **every** tested package. MediaSession transport controls require an enabled Notification Listener; without it, fall back to media keys + a11y and report access status in Self-Check.

## Decisions

1. **Before/after session snapshot** — only pause sessions whose identity appeared after the before-snapshot for the tested package. Never send global media keys when music was already active before and no new package session is observed.
2. **Generic window dismiss first** — any package window with `isInPictureInPictureMode` or floating/mini-player heuristics gets a close control press; YouTube ✕ / VLC popup helpers are package-specific overlays on that path.
3. **Notification scenario is deterministic** — shade via `GLOBAL_ACTION_NOTIFICATIONS`; match controls by package / contentDescription; verify with PlaybackState + `isMusicActive` + toggled a11y description. No full-node TTS.
4. **Missing shade media widget** → `UNSUPPORTED` or `SKIPPED` with a machine reason code, not `FAILED`.
5. **Cleanup failure is batch-visible** — sets `COMPLETED_WITH_ERRORS` and a short spoken warning; individual app/scenario may still be PASSED if the functional check succeeded.

## Risks

- Without Notification Listener, MediaSession pause/verify is best-effort (`isMusicActive` + a11y). Self-Check surfaces this; we do not auto-open Settings.
- OEM shade trees differ — fixtures cover YouTube / VLC / Ya.Music / audiobook / unknown-app shapes; unmatched → UNSUPPORTED.
